package org.kduda.greedy.rules.benchmark

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.SparkSession
import org.apache.spark.sql.functions._
import org.apache.spark.sql.types.DecimalType
import org.kduda.greedy.rules.DecisionTables
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RoundListener
import org.kduda.greedy.rules.Rounds
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.Tables
import org.kduda.greedy.testing.golden.InputTables

import java.nio.file.Files
import java.nio.file.Paths
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeoutException
import scala.collection.mutable
import scala.concurrent.Await
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.concurrent.duration._
import scala.util.Failure
import scala.util.Success
import scala.util.Try

/** Measures time and memory of the engine on the local Spark services (`make benchmark`), and writes the numbers to a
  * file, from which [[BenchmarkReport]] makes charts and tables.
  *
  * The Connect server is started again before each case, so that none profits or suffers from the one before. The case
  * runs once to warm up; then runs whose time counts, with nothing but a look at the containers now and then; then a
  * run that stops after every round to collect the garbage and to ask Spark what the round did.
  */
object EngineBenchmark {
  private val TimedRuns = 3

  /** A case that takes longer to warm up is measured by that run alone. */
  private val Long = 2.minutes

  /** A run that has not ended by then is stopped, and its case says so. */
  private val Limit = 15.minutes

  /** How many rows, columns, mode and heuristic. */
  private final case class Case(
      group: String,
      name: String,
      mode: Mode,
      heuristic: Heuristic,
      data: SparkSession => DataFrame
  )

  private val repoRoot = Paths.get(sys.props.getOrElse("greedy.repo.root", "."))
  private val remote = sys.props.getOrElse("greedy.spark.remote", "sc://localhost:15002")

  private val cases: Seq[Case] = {
    val real = for {
      file <- Seq("nursery", "mushroom")
      mode <- Seq(Mode.DECISION_TABLE, Mode.INFORMATION_SYSTEM)
      heuristic <- Seq(Heuristic.M, Heuristic.LOG)
    } yield {
      lazy val table = InMemoryTable.fromInput(InputTables.INSTANCE.read(repoRoot.resolve(s"datasets/uci/$file.csv")))
      Case("files", s"$file ${mode.code} ${heuristic.code}", mode, heuristic, Tables.dataFrame(_, table))
    }
    val rows = Seq(1000L, 10000L, 100000L, 1000000L).map { rows =>
      Case(
        "rows",
        s"$rows rows",
        Mode.DECISION_TABLE,
        Heuristic.M,
        GeneratedTables.table(_, rows, columns = 10, seed = 1)
      )
    }
    val columns = Seq(10, 20, 40).map { columns =>
      Case(
        "columns",
        s"$columns columns",
        Mode.INFORMATION_SYSTEM,
        Heuristic.M,
        GeneratedTables.table(_, 10000, columns, seed = 1)
      )
    }
    real ++ rows ++ columns
  }

  /** `<label> [<regular expression that names cases>]`. A case that is measured again takes the place of the old one.
    */
  def main(args: Array[String]): Unit = {
    val label = args(0)
    val wanted = args.lift(1).filter(_.nonEmpty).getOrElse("").r.unanchored
    val file = repoRoot.resolve(s"docs/benchmarks/engine/$label.json")
    val jobs = new SparkJobs(sys.props.getOrElse("greedy.spark.ui", "http://localhost:4040/api/v1"))
    for (one <- cases if wanted.matches(s"${one.group}: ${one.name}")) {
      restart()
      val measured = measure(one, jobs)
      println(s"BENCHMARK ${line(measured)}")
      val before = if (Files.exists(file)) Measured.read(file).cases else Nil
      val all = before.filterNot(_.name == one.name) :+ measured
      val commit = SparkProcess.run("git", "-C", repoRoot.toAbsolutePath.toString, "rev-parse", "--short", "HEAD")
      val inOrder = cases.flatMap(c => all.find(_.name == c.name))
      Measured.write(
        Measured(label, commit, LocalDate.now.toString, machine(), jobs.settings(), inOrder),
        file
      )
    }
  }

  private def line(measured: CaseMeasured): String = {
    import measured._
    val times = seconds.map(s => f"$s%.1f").mkString(" ")
    def mb(value: Double) = f"${value / 1e6}%.0f"
    problem.getOrElse(
      f"$group: $name: $times s, ${roundSeconds.size} rounds, ${measured.rules} rules; CPU ${cpuSeconds.driver}%.0f + " +
        f"${cpuSeconds.executor}%.0f s; peak ${mb(peak.driver)} + ${mb(peak.executor)} MB; heap in use " +
        f"${mb(most(_.heap.driver))} + ${mb(most(_.heap.executor))} MB; kept ${mb(most(_.checkpoints))} MB; " +
        f"spilled ${mb(spilled)}, shuffled ${mb(shuffled)} MB"
    )
  }

  private def machine(): Map[String, String] = {
    def info(field: String) = SparkProcess.run("docker", "info", "--format", s"{{.$field}}")
    Map("processors" -> info("NCPU"), "memory" -> info("MemTotal"))
  }

  /** Both processes start anew: the executor belongs to the server. */
  private def restart(): Unit = {
    val server = SparkProcess.run("docker", "ps", "-q", "--filter", "label=com.docker.compose.service=spark-connect")
    SparkProcess.run("docker", "restart", server)
    val deadline = 2.minutes.fromNow
    while (
      !Try(SparkProcess.run("docker", "inspect", "-f", "{{.State.Health.Status}}", server)).toOption.contains("healthy")
    ) {
      if (deadline.isOverdue()) throw new TimeoutException("the Connect server does not start")
      Thread.sleep(500)
    }
  }

  private def measure(one: Case, jobs: SparkJobs): CaseMeasured = {
    // the executor starts with the first query
    inSession((session, _) => session.range(1000).agg(sum("id")).collect())
    val (rows, columns, dataHash) = inSession { (session, _) =>
      val data = one.data(session)
      val (count, hash) = hashed(data)
      (count, data.columns.length, hash)
    }
    val driver = new SparkProcess("spark-connect", "SparkSubmit")
    val executor = new SparkProcess("spark-worker", "CoarseGrainedExecutorBackend")

    def timed(): Timed = {
      val collected = PerProcess(driver.collecting(), executor.collecting())
      val ((run, onExecutor), onDriver) = driver.watched(executor.watched(induce(one, (_, _) => ())))
      Timed(
        run,
        PerProcess(onDriver.cpuSeconds, onExecutor.cpuSeconds),
        PerProcess(onDriver.memory, onExecutor.memory),
        PerProcess(driver.collecting() - collected.driver, executor.collecting() - collected.executor)
      )
    }

    val result = Try {
      val warm = timed()
      val runs = if (warm.run.seconds > Long.toSeconds) Seq(warm) else Seq.fill(TimedRuns)(timed())
      val middle = runs.sortBy(_.run.seconds).apply(runs.size / 2)
      val rounds = mutable.ArrayBuffer.empty[RoundMeasured]
      val works = mutable.ArrayBuffer.empty[SparkJobs.Work]
      val looked = induce(
        one,
        (tag, _) => {
          works += jobs.since(tag, works.lastOption.map(_.last).getOrElse(-1))
          val heap = PerProcess(driver.heapInUse(), executor.heapInUse())
          rounds += RoundMeasured(works.last.jobs, works.last.tasks, heap, jobs.kept())
        }
      )
      val hashes = (runs.map(_.run.rulesHash) :+ looked.rulesHash).distinct
      if (hashes.size > 1) throw new IllegalStateException(s"other rules in every run: $hashes")
      CaseMeasured(
        name = one.name,
        group = one.group,
        rows = rows,
        columns = columns,
        problem = None,
        dataHash = dataHash,
        rules = looked.rules,
        rulesHash = looked.rulesHash,
        seconds = runs.map(_.run.seconds),
        roundSeconds = middle.run.roundSeconds,
        cpuSeconds = middle.cpu,
        peak = middle.peak,
        collecting = middle.collecting,
        rounds = rounds.toSeq,
        taskMemory = works.map(_.taskMemory).maxOption.getOrElse(0),
        spilled = works.map(_.spilled).sum,
        shuffled = works.map(_.shuffled).sum
      )
    }
    result match {
      case Success(measured) => measured
      case Failure(e)        =>
        val said = if (e.isInstanceOf[TimeoutException]) s"not done after ${Limit.toMinutes} minutes" else firstLine(e)
        val nothing = PerProcess(0, 0)
        CaseMeasured(
          one.name,
          one.group,
          rows,
          columns,
          Some(said),
          dataHash,
          0,
          "",
          Nil,
          Nil,
          nothing,
          nothing,
          nothing,
          Nil,
          0,
          0,
          0
        )
    }
  }

  private def firstLine(e: Throwable): String = s"$e".linesIterator.next().take(200)

  private final case class Run(seconds: Double, roundSeconds: Seq[Double], rules: Long, rulesHash: String)

  private final case class Timed(run: Run, cpu: PerProcess, peak: PerProcess, collecting: PerProcess)

  /** Finds the rules in a session of its own, and reads them where they are; `afterRound` gets the tag of its jobs. */
  private def induce(one: Case, afterRound: (String, Int) => Unit): Run = inSession { (session, tag) =>
    val started = System.nanoTime()
    val ends = mutable.ArrayBuffer(started)
    val listener: RoundListener = (round, _) => {
      afterRound(tag, round)
      ends += System.nanoTime()
    }
    val rules = Rounds.run(DecisionTables.prepare(one.data(session), one.mode), one.heuristic, listener)
    val (count, hash) = hashed(rules)
    def seconds(from: Long, to: Long) = (to - from) / 1e9
    Run(seconds(started, System.nanoTime()), ends.toSeq.zip(ends.toSeq.drop(1)).map((seconds _).tupled), count, hash)
  }

  /** How many rows, and a number that is the same for the same rows in any order. */
  private def hashed(data: DataFrame): (Long, String) = {
    val hash: Column = xxhash64(data.columns.toSeq.map(name => to_json(struct(data(s"`$name`")))): _*)
    val row = data.agg(count(lit(1)), coalesce(sum(hash.cast(DecimalType(38, 0))), lit(0))).collect().head
    (row.getLong(0), row.get(1).toString)
  }

  /** Runs `action` in a new session whose jobs have a tag, and stops it once the [[Limit]] is over. */
  private def inSession[A](action: (SparkSession, String) => A): A = {
    val tag = s"greedy-benchmark-${UUID.randomUUID()}"
    val session = SparkSession.builder().remote(remote).create()
    try {
      val result = Future {
        session.addTag(tag)
        action(session, tag)
      }
      try Await.result(result, Limit)
      catch {
        case e: TimeoutException =>
          session.interruptAll()
          throw e
      }
    } finally session.close()
  }
}

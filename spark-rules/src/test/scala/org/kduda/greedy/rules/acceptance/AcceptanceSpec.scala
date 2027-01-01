package org.kduda.greedy.rules.acceptance

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.SparkSession
import org.kduda.greedy.rules.DecisionTables
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RoundListener
import org.kduda.greedy.rules.Rounds
import org.kduda.greedy.rules.benchmark.GeneratedTables
import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.Polling
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.Tables
import org.kduda.greedy.rules.testing.TestSpark
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.InputTables
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.nio.file.Path
import java.nio.file.Paths
import java.util.UUID
import scala.collection.mutable
import scala.concurrent.Await
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.concurrent.duration._
import scala.jdk.CollectionConverters._

/** The engine on the local Spark services (`make acceptance`: `make spark-up`, then the Gradle task `acceptance`), over
  * Spark Connect. Each run gets its own Connect session, tagged `greedy-acceptance-<uuid>`, and its jobs are counted
  * through the driver's REST API (`greedy.spark.ui`). The numbers go to standard output, prefixed `ACCEPTANCE`, for
  * `docs/plans/phase-3-notes.md`.
  *
  * A run calls `DecisionTables.prepare` and then `Rounds.run`, which is all `RuleInduction.induce` does, so the jobs of
  * the preparation, of each round and of reading the rules can be counted apart.
  */
class AcceptanceSpec extends AnyFunSuite with Matchers with BeforeAndAfterAll {
  import AcceptanceSpec._

  private val ui = new SparkUi(sys.props.getOrElse("greedy.spark.ui", "http://localhost:4040/api/v1"))
  private val corpus = GoldenCorpus.Companion.fromSystemProperties()
  private val repoRoot = Paths.get(sys.props.getOrElse("greedy.repo.root", "."))

  private lazy val paperSample = read(corpus.input("fixtures/paper-sample"))
  private lazy val nursery = read(repoRoot.resolve("datasets/uci/nursery.csv"))
  private lazy val mushroom = read(repoRoot.resolve("datasets/uci/mushroom.csv"))

  /** The rendered rules of each nursery run on its own, by mode and heuristic. */
  private val alone = mutable.Map.empty[(Mode, Heuristic), Seq[String]]

  /** The seconds of each nursery run on its own, by mode and heuristic. */
  private val timed = mutable.Map.empty[(Mode, Heuristic), Double]

  /** Persisted RDD storage before any run. */
  private var storageBefore = Storage(0, 0)

  override def beforeAll(): Unit = {
    storageBefore = ui.storage()
    report(s"storage before the runs: $storageBefore")
  }

  // Mode is throughout: paper-sample's decision column is constant, so in mode dt it has no rules and no rounds
  test("job counts per round do not grow with the rows") {
    val runs = Seq(
      "paper-sample (3 rows)" -> paperSample,
      "nursery, first 300 rows" -> nursery.copy(rows = nursery.rows.take(300)),
      "nursery (12,960 rows)" -> nursery
    ).map { case (name, table) => name -> run(table, Mode.INFORMATION_SYSTEM, Heuristic.M, countJobs = true) }
    runs.foreach { case (name, r) =>
      report(
        f"jobs $name is M: preparation ${r.jobs.preparation}, per round ${r.jobs.perRound.mkString(" ")}, " +
          f"reading the rules ${r.jobs.output}, total ${r.jobs.total}; ${r.seconds}%.1f s, ${r.rules.size} rules"
      )
    }
    val small = runs(1)._2.jobs.perRound
    val (first, later) = (small.head + Margin, small.tail.max + Margin)
    report(s"jobs: at most $first in the first round and $later in a later one, each with a margin of $Margin")
    runs.foreach { case (name, r) =>
      withClue(s"$name: ") {
        r.jobs.perRound.head should be <= first
        all(r.jobs.perRound.tail) should be <= later
        r.jobs.total should be <= first + r.jobs.perRound.size * later
      }
    }
  }

  test("a 3-row file takes under 5 s on a warm server") {
    val first = run(paperSample, Mode.INFORMATION_SYSTEM, Heuristic.M)
    val second = run(paperSample, Mode.INFORMATION_SYSTEM, Heuristic.M)
    report(
      f"speed paper-sample is M: first ${first.seconds}%.2f s, second ${second.seconds}%.2f s, ${second.rules.size} rules"
    )
    second.rules should not be empty
    second.seconds should be < 5.0
  }

  test("nursery: every heuristic in both modes, rules equal to the reference implementation's") {
    for (mode <- Mode.values.toSeq; heuristic <- Heuristic.values.toSeq) {
      val r = runLikeTheOracle("nursery", nursery, mode, heuristic)
      alone((mode, heuristic)) = r.rules
      timed((mode, heuristic)) = r.seconds
    }
  }

  // Wide: 22 condition columns against nursery's 8, so 23 decision tables in mode is
  test("mushroom: every heuristic in mode dt, M and log in mode is, rules equal to the reference implementation's") {
    val runs = Heuristic.values.toSeq.map(Mode.DECISION_TABLE -> _) ++
      Seq(Heuristic.M, Heuristic.LOG).map(Mode.INFORMATION_SYSTEM -> _)
    for ((mode, heuristic) <- runs) runLikeTheOracle("mushroom", mushroom, mode, heuristic)
  }

  test(s"nursery: log takes at most $LogSlack times as long as the slowest other heuristic") {
    for (mode <- Mode.values.toSeq) {
      val others = Heuristic.values.toSeq.filter(_ != Heuristic.LOG).map(h => timed((mode, h))).max
      val log = timed((mode, Heuristic.LOG))
      report(f"log cost nursery ${mode.code}: log $log%.1f s, slowest other heuristic $others%.1f s")
      withClue(s"${mode.code}: ")(log should be <= LogSlack * others)
    }
  }

  // The server frees a closed session's checkpoints at its next GC (compose.yaml: spark.cleaner.periodicGC.interval)
  test("persisted storage returns to its level before the runs: checkpoints are released") {
    val peak = ui.storage()
    val limit = storageBefore.bytes + math.max(storageBefore.bytes / 10, ReleaseSlack)
    val started = System.nanoTime()
    var now = peak
    while (now.bytes > limit && System.nanoTime() - started < ReleaseWait.toNanos) {
      Thread.sleep(5000)
      now = ui.storage()
    }
    report(
      f"storage: before $storageBefore, after the runs $peak, after ${(System.nanoTime() - started) / 1e9}%.0f s $now " +
        s"(limit $limit bytes)"
    )
    now.bytes should be <= limit
  }

  // Rounds asks for a collection after a round, at most every two seconds, so the client lets go of the tables of the
  // rounds before (Connect's SessionCleaner), and the server drops them at its own next GC (periodic). Its plan cache,
  // which would hold the tables of the last 16 plans, is off (docker/spark/spark-defaults.conf). On a warm server several
  // rounds of nursery fit into two seconds and would all be there at the end, so each waits that long here. First this
  // test asks for no collection itself, and the last rounds may still be there; then it does, and only what the rules
  // read may
  test("while its session is open, a run holds the checkpoints its rules read and those of its last rounds only") {
    val session = SparkSession.builder().remote(TestSpark.remoteUrl).create()
    try {
      // tables of a run before this one would go meanwhile, and make room for those this run should have released
      val before = settled(0)
      var rounds = 0
      val listener: RoundListener = (round, _) => {
        rounds = round
        Thread.sleep(BetweenCollections.toMillis)
      }
      val rules = induced(session, nursery, Mode.INFORMATION_SYSTEM, Heuristic.M, listener)
      val atEnd = ui.storage()
      val limit = before.rdds + rounds + LastRounds * TablesPerRound
      val released = settled(limit)
      report(
        s"open session nursery is M: $rounds rounds; storage before $before, at the end $atEnd, " +
          s"then $released (limit $limit RDDs)"
      )
      released.rdds should be <= limit
      System.gc()
      val kept = settled(before.rdds + rounds)
      report(s"open session nursery is M: after a collection $kept (limit ${before.rdds + rounds} RDDs)")
      kept.rdds should be <= before.rdds + rounds
      Rules.render(Rules.rows(rules)) should contain theSameElementsAs alone((Mode.INFORMATION_SYSTEM, Heuristic.M))
    } finally session.close()
  }

  // Rows are small as long as they carry their values together, and a round takes them apart into one row per value. In
  // parts of 64 MB, which Spark makes unless told otherwise, one task of the second round gets ten million of those and
  // the executor runs out of memory (docker/spark/spark-defaults.conf: advisoryPartitionSizeInBytes)
  test("a table with 40 columns gets through its largest round") {
    val session = SparkSession.builder().remote(TestSpark.remoteUrl).create()
    try {
      val started = System.nanoTime()
      val listener: RoundListener = (round, _) => if (round == LargestRound) throw new Reached
      val prepared =
        DecisionTables.prepare(GeneratedTables.table(session, 10000, 40, seed = 1), Mode.INFORMATION_SYSTEM)
      intercept[Reached](Rounds.run(prepared, Heuristic.M, listener))
      report(
        f"10,000 rows with 40 columns is M: round $LargestRound after ${(System.nanoTime() - started) / 1e9}%.0f s"
      )
    } finally session.close()
  }

  test("two runs at once on two sessions give the rules each gives alone") {
    val pair = Seq(Heuristic.RM, Heuristic.POLY)
    val started = System.nanoTime()
    val together = pair.map(h => Future(run(nursery, Mode.DECISION_TABLE, h)))
    val results = together.map(Await.result(_, 30.minutes))
    report(
      f"concurrency nursery dt RM and poly: ${results.map(r => f"${r.seconds}%.1f s").mkString(" and ")}, " +
        f"${(System.nanoTime() - started) / 1e9}%.1f s in all"
    )
    pair.zip(results).foreach { case (h, r) =>
      val expected =
        alone.getOrElseUpdate((Mode.DECISION_TABLE, h), run(nursery, Mode.DECISION_TABLE, h).rules)
      withClue(s"$h: ")(r.rules should contain theSameElementsAs expected)
    }
  }

  /** The rules of one induction in `session`; nothing else of the run stays referenced. */
  private def induced(
      session: SparkSession,
      table: InMemoryTable,
      mode: Mode,
      heuristic: Heuristic,
      listener: RoundListener
  ): DataFrame = Rounds.run(DecisionTables.prepare(Tables.dataFrame(session, table), mode), heuristic, listener)

  /** A run of `table` whose rules must be the reference implementation's; reports the times of both. */
  private def runLikeTheOracle(name: String, table: InMemoryTable, mode: Mode, heuristic: Heuristic): Run = {
    val r = run(table, mode, heuristic)
    val started = System.nanoTime()
    val expected = Rules.render(Oracle.induce(table, mode, heuristic, Semantics.Target))
    val oracleSeconds = (System.nanoTime() - started) / 1e9
    report(
      f"$name ${mode.code} ${heuristic.code}: ${r.seconds}%.1f s, ${r.rules.size} rules; oracle $oracleSeconds%.1f s"
    )
    withClue(s"$name ${mode.code} ${heuristic.code}: ")(r.rules should contain theSameElementsAs expected)
    r
  }

  /** What is stored once it is down to `rdds`, or after [[ReleaseWait]]. */
  private def settled(rdds: Int): Storage = {
    val started = System.nanoTime()
    var now = ui.storage()
    while (now.rdds > rdds && System.nanoTime() - started < ReleaseWait.toNanos) {
      Thread.sleep(5000)
      now = ui.storage()
    }
    now
  }

  /** One induction in a new Connect session; with `countJobs`, the jobs of each phase are read from the REST API. */
  private def run(table: InMemoryTable, mode: Mode, heuristic: Heuristic, countJobs: Boolean = false): Run = {
    val tag = s"greedy-acceptance-${UUID.randomUUID()}"
    val session = SparkSession.builder().remote(TestSpark.remoteUrl).create()
    try {
      session.addTag(tag)
      def jobs(): Int = if (countJobs) ui.settledJobs(tag) else 0
      val started = System.nanoTime()
      val prepared = DecisionTables.prepare(Tables.dataFrame(session, table), mode)
      val afterPreparation = jobs()
      val afterRounds = mutable.ArrayBuffer(afterPreparation)
      val listener: RoundListener = (_, _) => afterRounds += jobs()
      val rules = Rules.render(Rules.rows(Rounds.run(prepared, heuristic, listener)))
      val seconds = (System.nanoTime() - started) / 1e9
      val total = jobs()
      val perRound = afterRounds.toSeq.zip(afterRounds.toSeq.drop(1)).map { case (before, after) => after - before }
      Run(rules, seconds, Jobs(afterPreparation, perRound, total - afterRounds.last, total))
    } finally session.close()
  }
}

object AcceptanceSpec {

  /** Jobs a round may have beyond those of the first 300 rows, the first round and the later ones each by themselves,
    * because the first also reads the prepared table: a join can switch between broadcast and shuffle. The table with 3
    * rows is no measure for the others: its only round is also its last, which makes nothing for a next one and has
    * about 11 jobs less.
    */
  val Margin = 6

  /** How much longer than the slowest other heuristic log may take: its exact key costs more per candidate. */
  val LogSlack = 1.5

  /** The round of the table with 40 columns whose rows are behind the most nodes. */
  val LargestRound = 2

  /** Ends a run from its listener, once it has come far enough. */
  final class Reached extends RuntimeException

  /** Storage memory allowed above the level before the runs, when that level is near 0. */
  val ReleaseSlack: Long = 1024L * 1024

  /** The engine asks for a collection when a round ends, unless the last one was less than this ago. */
  val BetweenCollections: FiniteDuration = 2.seconds

  /** The round whose tables were in use at the last collection, and the one after it. */
  val LastRounds = 2

  /** The tables of a round besides the rules it finished: the rules with their choice, the new nodes, the rules and the
    * members at them.
    */
  val TablesPerRound = 4

  /** How long the released blocks may take to go. */
  val ReleaseWait: FiniteDuration = 3.minutes

  /** How long a run's jobs may take to finish in the REST API's view before the count fails. */
  val SettleWait: FiniteDuration = 2.minutes

  final case class Jobs(preparation: Int, perRound: Seq[Int], output: Int, total: Int)

  final case class Run(rules: Seq[String], seconds: Double, jobs: Jobs)

  /** Persisted RDDs on the server: how many, and their bytes in memory and on disk. */
  final case class Storage(rdds: Int, bytes: Long) {
    override def toString: String = s"$rdds RDDs, $bytes bytes"
  }

  def report(line: String): Unit = println(s"ACCEPTANCE $line")

  def read(path: Path): InMemoryTable = InMemoryTable.fromInput(InputTables.INSTANCE.read(path))

  /** The driver's REST API (`/api/v1`) of the Connect server's application. */
  final class SparkUi(base: String) {
    private val client = HttpClient.newHttpClient()
    private val mapper = new ObjectMapper()

    private def get(path: String): JsonNode = {
      val response = client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString())
      if (response.statusCode != 200) throw new IllegalStateException(s"GET $base$path: ${response.statusCode}")
      mapper.readTree(response.body)
    }

    private lazy val application: String = get("/applications").get(0).get("id").asText

    /** Jobs whose tags mention `tag`, once none of them runs and two reads 200 ms apart agree; fails after
      * [[SettleWait]].
      */
    def settledJobs(tag: String): Int = {
      def read(): (Int, Boolean) = {
        val tagged = get(s"/applications/$application/jobs").elements().asScala.toSeq.filter { job =>
          job.path("jobTags").elements().asScala.exists(_.asText.contains(tag))
        }
        (tagged.size, tagged.exists(_.get("status").asText == "RUNNING"))
      }
      val (jobs, _) = Polling.settle(200.millis, SettleWait)(() => read()) { case (_, running) => !running }
      jobs
    }

    /** Persisted RDDs (`/storage/rdd`). The executors' `memoryUsed` is no measure: after the nursery runs it read 3.6
      * GB on a driver with 455 MB of storage memory.
      */
    def storage(): Storage = {
      val rdds = get(s"/applications/$application/storage/rdd").elements().asScala.toSeq
      Storage(rdds.size, rdds.map(rdd => rdd.get("memoryUsed").asLong + rdd.get("diskUsed").asLong).sum)
    }
  }
}

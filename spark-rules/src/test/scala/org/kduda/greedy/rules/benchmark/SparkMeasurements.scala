package org.kduda.greedy.rules.benchmark

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.kduda.greedy.rules.testing.Polling

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.TimeUnit
import scala.concurrent.duration._
import scala.io.Source
import scala.jdk.CollectionConverters._

/** What the driver's REST API says about the jobs of one run, which are found by its tag. */
final class SparkJobs(base: String) {
  import SparkJobs._

  private val client = HttpClient.newHttpClient()
  private val mapper = new ObjectMapper()

  private def get(path: String): JsonNode = {
    val response = client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString())
    if (response.statusCode != 200) throw new IllegalStateException(s"GET $base$path: ${response.statusCode}")
    mapper.readTree(response.body)
  }

  private def application: String = "/applications/" + get("/applications").get(0).get("id").asText

  /** The jobs of `tag` with a number above `after`, once all have ended. */
  def since(tag: String, after: Int): Work = {
    def read(): Seq[JsonNode] = get(s"$application/jobs").elements().asScala.toSeq.filter { job =>
      job.get("jobId").asInt > after && job.path("jobTags").elements().asScala.exists(_.asText.contains(tag))
    }
    val jobs = Polling.settle(200.millis, 1.minute)(() => read())(_.forall(_.get("status").asText != "RUNNING"))
    val stages = jobs.flatMap(_.get("stageIds").elements().asScala.map(_.asInt)).toSet
    val ended = get(s"$application/stages?status=complete")
      .elements()
      .asScala
      .toSeq
      .filter(stage => stages(stage.get("stageId").asInt))
    def sum(field: String) = ended.map(_.path(field).asDouble).sum
    Work(
      last = jobs.map(_.get("jobId").asInt).maxOption.getOrElse(after),
      jobs = jobs.size,
      tasks = sum("numCompleteTasks").toInt,
      taskMemory = ended
        .map(stage => stage.path("peakExecutionMemory").asDouble / stage.path("numCompleteTasks").asDouble.max(1))
        .maxOption
        .getOrElse(0),
      spilled = sum("diskBytesSpilled"),
      shuffled = sum("shuffleWriteBytes")
    )
  }

  /** Bytes of the tables kept between queries, in memory and on disk. */
  def kept(): Double = get(s"$application/storage/rdd")
    .elements()
    .asScala
    .map(rdd => rdd.get("memoryUsed").asDouble + rdd.get("diskUsed").asDouble)
    .sum

  /** The settings that somebody made, without those that are different in every start. */
  def settings(): Map[String, String] = get(s"$application/environment")
    .get("sparkProperties")
    .elements()
    .asScala
    .map(pair => pair.get(0).asText -> pair.get(1).asText)
    .filterNot { case (key, _) => Different.exists(key.startsWith) }
    .toMap
}

object SparkJobs {
  private val Different =
    Seq("spark.app.", "spark.driver.port", "spark.repl", "spark.jars", "spark.submit", "spark.sql.warehouse")

  /** What some jobs did; `last` is the number of the last. */
  final case class Work(last: Int, jobs: Int, tasks: Int, taskMemory: Double, spilled: Double, shuffled: Double)
}

/** One of the two Java processes that find rules, in its container of the local stack. */
final class SparkProcess(service: String, mainClass: String) {
  import SparkProcess._

  private val container = run("docker", "ps", "-q", "--filter", s"label=com.docker.compose.service=$service")

  private def inside(command: String): String = run("docker", "exec", container, "sh", "-c", command)

  /** The Java process, which is another one after each start of the server. */
  private def pid: String = inside(s"jps -l | awk '/$mainClass/{print $$1}' | head -1")

  /** Bytes of the heap still in use after a garbage collection, which this starts. */
  def heapInUse(): Double = {
    val columns = inside(s"p=$pid; jcmd $$p GC.run > /dev/null; jstat -gc $$p").linesIterator.toSeq.takeRight(2)
    val sizes = columns.head.trim.split("\\s+").zip(columns.last.trim.split("\\s+")).toMap
    Seq("S0U", "S1U", "EU", "OU").map(sizes(_).toDouble).sum * 1024
  }

  /** Seconds spent collecting garbage since the process started. */
  def collecting(): Double = inside(s"jstat -gcutil $pid").linesIterator.toSeq.last.trim.split("\\s+").last.toDouble

  /** Runs `action` and looks at the container four times a second meanwhile. */
  def watched[A](action: => A): (A, Used) = {
    val look =
      "awk '/^anon /{a=$2} /^usage_usec/{c=$2} END{print a, c}' /sys/fs/cgroup/memory.stat /sys/fs/cgroup/cpu.stat"
    // ends with its input, so that nothing is left running in the container
    val loop = s"while :; do $look; read -t 0.25 x; [ $$? -gt 128 ] || exit; done"
    val watch = new ProcessBuilder("docker", "exec", "-i", container, "bash", "-c", loop).start()
    val looks = scala.collection.mutable.ArrayBuffer.empty[Array[Double]]
    val reader = new Thread(() =>
      Source.fromInputStream(watch.getInputStream, UTF_8.name).getLines().foreach { line =>
        looks.synchronized(looks += line.split(" ").map(_.toDouble)): Unit
      }
    )
    reader.start()
    val result =
      try action
      finally {
        watch.getOutputStream.close()
        if (!watch.waitFor(10, TimeUnit.SECONDS)) watch.destroyForcibly(): Unit
        reader.join()
      }
    val all = looks.toSeq
    (result, if (all.isEmpty) Used(0, 0) else Used(all.map(_(0)).max, (all.last(1) - all.head(1)) / 1e6))
  }
}

object SparkProcess {

  /** The most memory in use at once, in bytes, and the time of all processors, in seconds. */
  final case class Used(memory: Double, cpuSeconds: Double)

  def run(command: String*): String = {
    val process = new ProcessBuilder(command: _*).redirectErrorStream(true).start()
    val output = new String(process.getInputStream.readAllBytes(), UTF_8).trim
    if (process.waitFor() != 0) throw new IllegalStateException(s"${command.mkString(" ")}: $output")
    output
  }
}

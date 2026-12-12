package org.kduda.greedy.rules.testing

import org.apache.spark.sql.SparkSession
import org.kduda.greedy.testing.containers.SparkConnectContainer

/** The Spark session the tests share, one per test JVM. System property `greedy.spark.session` picks it: `classic`
  * (also the default, e.g. when run from an IDE) is an in-process local session, `connect` a Spark Connect session on
  * the server in `SparkConnectContainer.shared`, `remote` a Spark Connect session on the server at the `sc://` URL in
  * `greedy.spark.remote` (the `acceptance` task: the local Spark services). The classic session runs on `local[2]`, or
  * on the master in system property `greedy.spark.master` (the `golden` task: `local[4]`). The tests compile against
  * `spark-sql-api` only, so the same code runs on either session; the build puts the matching runtime on the classpath
  * (`test`: classic, `integrationTest`: Connect).
  */
object TestSpark {

  val mode: String = sys.props.getOrElse("greedy.spark.session", "classic")

  /** The server of mode `remote`. */
  def remoteUrl: String =
    sys.props.getOrElse("greedy.spark.remote", throw new IllegalStateException("greedy.spark.remote is not set"))

  lazy val session: SparkSession = mode match {
    case "classic" =>
      SparkSession
        .builder()
        .master(sys.props.getOrElse("greedy.spark.master", "local[2]"))
        .appName("greedy-tests")
        .config("spark.sql.shuffle.partitions", "4")
        .config("spark.ui.enabled", "false")
        .getOrCreate()
    case "connect" =>
      SparkSession.builder().remote(SparkConnectContainer.getShared.connectUrl()).getOrCreate()
    case "remote" =>
      SparkSession.builder().remote(remoteUrl).getOrCreate()
    case other =>
      throw new IllegalArgumentException(
        s"greedy.spark.session=$other is not supported (expected: classic, connect or remote)"
      )
  }
}

package org.kduda.greedy.rules

/** The app's PostgreSQL database as Spark's executors reach it. It has no `toString`, which would show the password.
  *
  * @param url
  *   the JDBC URL, resolved on the executors
  * @param fetchSize
  *   rows per round trip when reading
  */
final class JdbcSource(val url: String, val user: String, val password: String, val fetchSize: Int) {

  private[rules] def connection: Map[String, String] =
    Map("url" -> url, "user" -> user, "password" -> password, "driver" -> "org.postgresql.Driver")
}

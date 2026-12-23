package org.kduda.greedy.app.domain

/** What was asked for does not exist, or belongs to someone else: the caller cannot tell which. */
class NotFound : RuntimeException()

/** What was asked for exists, but its status does not allow the request. */
class NotReady : RuntimeException()

/** What a user, or the app, may have only so many of. */
enum class Limit { FILES, FILE_SIZE, STORAGE, WAITING_SEARCHES, DOWNLOADS }

/** One more would be too many. [maximum] is the limit as the user reads it. */
class LimitReached(
	val limit: Limit,
	val maximum: String,
) : RuntimeException("$limit: $maximum")

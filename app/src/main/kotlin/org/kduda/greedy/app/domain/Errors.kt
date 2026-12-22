package org.kduda.greedy.app.domain

/** What was asked for does not exist, or belongs to someone else: the caller cannot tell which. */
class NotFound : RuntimeException()

/** What was asked for exists, but its status does not allow the request. */
class NotReady : RuntimeException()

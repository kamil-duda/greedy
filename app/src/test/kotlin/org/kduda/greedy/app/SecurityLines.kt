package org.kduda.greedy.app

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

/** What [block] leaves in the log under the name `security`: the level and the line of each. */
fun securityLines(block: () -> Unit): List<String> {
	val logger = LoggerFactory.getLogger("security") as Logger
	val lines = ListAppender<ILoggingEvent>().apply { start() }
	logger.addAppender(lines)
	try {
		block()
	} finally {
		logger.detachAppender(lines)
	}
	return lines.list.map { "${it.level} ${it.formattedMessage}" }
}

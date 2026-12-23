package org.kduda.greedy.app.runs

import jakarta.annotation.PreDestroy
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.DatasetDeleting
import org.kduda.greedy.app.datasets.DatasetReady
import org.kduda.greedy.app.domain.RunId
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.core.task.SimpleAsyncTaskExecutor
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Starts the runs that wait in the database, a few at a time for all users together ([RunProgress.next] says whose turn
 * it is). Looks for the next one whenever something changes: a new run, a file that is ready, a run that has ended.
 */
@Component
class RunQueue(
	private val progress: RunProgress,
	private val executor: RunExecutor,
	private val going: GoingRuns,
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val atOnce = properties.searches.atOnce

	/** Daemons: a run that is going does not keep the app from stopping, and the next start fails it. */
	private val threads = SimpleAsyncTaskExecutor("search-").apply { isDaemon = true }
	private var closed = false

	/** Starts runs while there are places and runs that can start. */
	@Synchronized
	fun dispatch() {
		while (!closed && going.ids().size < atOnce) start(progress.next() ?: return)
	}

	/** Ends the runs that nobody executes and starts what can start. Regularly, and before the server is there. */
	@Scheduled(initialDelayString = RECHECK, fixedDelayString = RECHECK)
	fun recheck() {
		left().forEach(executor::abandon)
		dispatch()
	}

	/** A run that waits is called off, one that is going stops soon, one that has ended stays as it is. */
	fun stop(id: RunId) {
		if (!progress.callOff(id)) going.stop(id)
	}

	@EventListener
	fun on(
		@Suppress("UNUSED_PARAMETER") event: DatasetReady,
	) = dispatch()

	/** The deletion waits for the runs that are going; those that wait are its own business. */
	@EventListener
	fun on(event: DatasetDeleting) = progress.running().filter { it.dataset == event.id }.forEach { going.stop(it.id) }

	@PreDestroy
	@Synchronized
	fun close() {
		closed = true
	}

	private fun start(run: Run) {
		going.add(run.id)
		var started = false
		try {
			started = progress.start(run.id)
		} finally {
			if (!started) going.remove(run.id)
		}
		if (started) threads.execute { work(run) }
	}

	@Suppress("TooGenericExceptionCaught") // whatever goes wrong, the place must become free
	private fun work(run: Run) {
		try {
			executor.execute(run)
		} catch (e: Exception) {
			log.error("The end of run {} could not be stored, which is tried again later", run.id.value, e)
		} finally {
			going.remove(run.id)
			dispatch()
		}
	}

	/** Nothing starts meanwhile, and what ends meanwhile is still among [going] as they were before. */
	@Synchronized
	private fun left(): List<Run> {
		val mine = going.ids()
		return progress.running().filter { it.id !in mine }
	}

	private companion object {
		const val RECHECK = "\${greedy.searches.recheck}"
	}
}

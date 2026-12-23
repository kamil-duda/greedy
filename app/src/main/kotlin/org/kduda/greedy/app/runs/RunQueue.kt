package org.kduda.greedy.app.runs

import jakarta.annotation.PreDestroy
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.DatasetReady
import org.kduda.greedy.app.domain.RunId
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.core.task.SimpleAsyncTaskExecutor
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * Starts the runs that wait in the database, a few at a time for all users together ([RunProgress.next] says whose turn
 * it is). Looks for the next one whenever something changes: a new run, a file that is ready, a run that has ended.
 */
@Component
class RunQueue(
	private val progress: RunProgress,
	private val executor: RunExecutor,
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val atOnce = properties.searches.atOnce

	/**
	 * The runs this process executes. A run is here before it is RUNNING in the database and until it is not, so a RUNNING
	 * run that is not here has nobody who executes it.
	 */
	private val going = ConcurrentHashMap.newKeySet<RunId>()

	/** Daemons: a run that is going does not keep the app from stopping, and the next start fails it. */
	private val threads = SimpleAsyncTaskExecutor("search-").apply { isDaemon = true }
	private var closed = false

	/** Starts runs while there are places and runs that can start. */
	@Synchronized
	fun dispatch() {
		while (!closed && going.size < atOnce) start(progress.next() ?: return)
	}

	/** Ends the runs that nobody executes and starts what can start. Regularly, and before the server is there. */
	@Scheduled(initialDelayString = RECHECK, fixedDelayString = RECHECK)
	fun recheck() {
		left().forEach(executor::abandon)
		dispatch()
	}

	@EventListener
	fun on(
		@Suppress("UNUSED_PARAMETER") event: DatasetReady,
	) = dispatch()

	@PreDestroy
	@Synchronized
	fun close() {
		closed = true
	}

	private fun start(run: Run) {
		going += run.id
		var started = false
		try {
			started = progress.start(run.id)
		} finally {
			if (!started) going -= run.id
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
			going -= run.id
			dispatch()
		}
	}

	/** Nothing starts meanwhile, and what ends meanwhile is still among [going] as they were before. */
	@Synchronized
	private fun left(): List<Run> {
		val mine = going.toSet()
		return progress.running().filter { it.id !in mine }
	}

	private companion object {
		const val RECHECK = "\${greedy.searches.recheck}"
	}
}

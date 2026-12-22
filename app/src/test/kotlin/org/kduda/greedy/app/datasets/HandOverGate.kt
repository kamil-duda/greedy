package org.kduda.greedy.app.datasets

import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.core.task.TaskExecutor
import java.util.concurrent.atomic.AtomicInteger

/** Stands in front of the storage executor: counts the jobs given to it, and keeps them waiting while [hold] is on. */
class HandOverGate :
	BeanPostProcessor,
	TaskExecutor {
	private lateinit var executor: TaskExecutor
	private val waiting = mutableListOf<Runnable>()
	private val jobs = AtomicInteger()
	private var held = false

	val count: Int get() = jobs.get()

	override fun postProcessAfterInitialization(
		bean: Any,
		beanName: String,
	): Any {
		if (beanName != TusConfiguration.STORAGE_EXECUTOR) return bean
		executor = bean as TaskExecutor
		return this
	}

	override fun execute(task: Runnable) {
		jobs.incrementAndGet()
		synchronized(waiting) { if (held) waiting.add(task) else executor.execute(task) }
	}

	fun hold() = synchronized(waiting) { held = true }

	fun release() =
		synchronized(waiting) {
			held = false
			waiting.forEach(executor::execute)
			waiting.clear()
		}
}

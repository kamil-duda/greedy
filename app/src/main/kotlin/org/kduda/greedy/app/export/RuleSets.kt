package org.kduda.greedy.app.export

/**
 * The rules that decide one column of a file, with their numbers known before the first is read. What a function gives
 * to `read` can be gone through once, and only until `read` returns.
 */
interface RuleSet {
	/** The place of the decided column in the file, from 0. */
	val column: Int

	val decisionCount: Long

	val ruleCount: Long

	/** Every value that a rule decides, once. */
	fun decisions(read: (Sequence<String>) -> Unit)

	fun rules(read: (Sequence<Rule>) -> Unit)
}

/** [rules] that are few enough to be held in memory. */
class RuleList(
	override val column: Int,
	private val rules: List<Rule>,
) : RuleSet {
	private val decisions = rules.map { it.decision }.distinct()

	override val decisionCount = decisions.size.toLong()

	override val ruleCount = rules.size.toLong()

	override fun decisions(read: (Sequence<String>) -> Unit) = read(decisions.asSequence())

	override fun rules(read: (Sequence<Rule>) -> Unit) = read(rules.asSequence())
}

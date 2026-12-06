package org.kduda.greedy.app.export

/** One condition of a rule, `attribute = value`. An empty cell is the value `""`, never null. */
data class Condition(
	val attribute: String,
	val value: String,
)

/**
 * A decision rule as the exports read it: the conditions in the order they were chosen, the decided attribute and
 * value, and the support (the number of distinct rows matching every condition and the decision).
 */
data class Rule(
	val decisionAttribute: String,
	val conditions: List<Condition>,
	val decision: String,
	val support: Long,
)

package org.kduda.greedy.rules

import org.kduda.greedy.rules.behaviours.RulePropertiesBehaviour
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.EngineInducer

/** [[RulePropertiesBehaviour]] on [[RuleInduction.induce]]. */
class RulePropertiesSpec extends RulePropertiesBehaviour(EngineInducer, Semantics.afterRegistry(10))

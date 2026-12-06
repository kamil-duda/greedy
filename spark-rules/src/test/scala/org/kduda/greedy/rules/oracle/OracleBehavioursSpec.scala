package org.kduda.greedy.rules.oracle

import org.kduda.greedy.rules.behaviours.HeuristicChoiceBehaviour
import org.kduda.greedy.rules.behaviours.PreparationBehaviour
import org.kduda.greedy.rules.behaviours.RulePropertiesBehaviour
import org.kduda.greedy.rules.testing.OracleInducer

// The behaviours the engine must show, on the reference implementation with the target semantics

class OracleHeuristicChoiceSpec extends HeuristicChoiceBehaviour(OracleInducer(Semantics.Target))

class OraclePreparationSpec extends PreparationBehaviour(OracleInducer(Semantics.Target))

class OracleRulePropertiesSpec extends RulePropertiesBehaviour(OracleInducer(Semantics.Target), Semantics.Target)

/** Legacy semantics: the generated tables whose empty conditions legacy left inconsistent make induction fail. */
class OracleLegacyRulePropertiesSpec
    extends RulePropertiesBehaviour(
      OracleInducer(Semantics.LegacyWithAscendingTies),
      Semantics.LegacyWithAscendingTies
    )

package org.kduda.greedy.rules

import org.kduda.greedy.rules.behaviours.RulePropertiesBehaviour
import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.EngineInducer

/** [[RulePropertiesBehaviour]] on [[RuleInduction.induce]]. Until registry #2 the engine resolves MCD ties its own way,
  * so tables with a tie are left out.
  */
class RulePropertiesSpec
    extends RulePropertiesBehaviour(
      EngineInducer,
      Semantics.LegacyWithAscendingTies,
      admits = (table, mode) => !Oracle.hasMcdTie(table, mode)
    )

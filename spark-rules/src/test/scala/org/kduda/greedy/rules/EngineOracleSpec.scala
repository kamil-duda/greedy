package org.kduda.greedy.rules

import org.kduda.greedy.rules.testing.EngineAgainstReference
import org.kduda.greedy.rules.testing.Generators

/** The engine against the reference implementation on small generated tables, in every run of the unit and integration
  * tests.
  */
class EngineOracleSpec extends EngineAgainstReference(Generators.tables, "generated tables")

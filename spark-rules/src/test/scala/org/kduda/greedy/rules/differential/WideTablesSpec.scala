package org.kduda.greedy.rules.differential

import org.kduda.greedy.rules.testing.EngineAgainstReference
import org.kduda.greedy.rules.testing.Generators

/** The engine against the reference implementation on wide tables with awkward names and values; it runs in the
  * `golden` task, which sets the number of samples.
  */
class WideTablesSpec extends EngineAgainstReference(Generators.wideTables, "wide tables with awkward names and values")

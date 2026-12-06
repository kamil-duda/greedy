package org.kduda.greedy.rules.testing

import org.scalactic.anyvals.PosInt
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks

/** ScalaCheck property checks with [[Generators.minSuccessful]] successful samples per property. */
trait ScalaCheckDefaults extends ScalaCheckPropertyChecks {
  implicit override val generatorDrivenConfig: PropertyCheckConfiguration =
    PropertyCheckConfiguration(minSuccessful = PosInt.ensuringValid(Generators.minSuccessful))
}

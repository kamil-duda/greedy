package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.domain.OwnerId

/** One of [owner]'s datasets is gone, with everything that belonged to it. */
data class DatasetDeleted(
	val owner: OwnerId,
)

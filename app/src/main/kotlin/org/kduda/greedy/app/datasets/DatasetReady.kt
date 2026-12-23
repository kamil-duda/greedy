package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.domain.DatasetId

/** A dataset has become READY, and that is committed. */
data class DatasetReady(
	val id: DatasetId,
)

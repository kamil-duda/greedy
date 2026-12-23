package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.domain.DatasetId

/** A dataset is DELETING from now on, and that is committed. Whatever still works with it should stop. */
data class DatasetDeleting(
	val id: DatasetId,
)

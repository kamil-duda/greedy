package org.kduda.greedy.app.domain

/** The id of a user (`users.id`); every row of user data carries its owner's id (`owner_id`). */
@JvmInline
value class OwnerId(
	val value: Long,
)

/** The id of an uploaded dataset (`datasets.id`). */
@JvmInline
value class DatasetId(
	val value: Long,
)

/** The id of a run of a heuristic on a dataset (`runs.id`). */
@JvmInline
value class RunId(
	val value: Long,
)

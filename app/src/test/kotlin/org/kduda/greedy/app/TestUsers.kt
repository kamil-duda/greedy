package org.kduda.greedy.app

import org.kduda.greedy.app.domain.OwnerId
import org.springframework.jdbc.core.JdbcTemplate

/** Users for tests, written straight into `users`: there is no account management to create them through yet. */
object TestUsers {
	/** A user named [name] with a random suffix (names are unique), role USER and a hash that matches no password. */
	fun create(
		jdbc: JdbcTemplate,
		name: String,
	): OwnerId =
		OwnerId(
			checkNotNull(
				jdbc.queryForObject(
					"insert into users (username, password_hash, role) values (?, '{noop}-', 'USER') returning id",
					Long::class.java,
					"$name-${System.nanoTime()}",
				),
			),
		)
}

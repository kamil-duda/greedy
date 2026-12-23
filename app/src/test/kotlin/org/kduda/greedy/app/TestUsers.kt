package org.kduda.greedy.app

import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

/** A user who can sign in. */
class TestUser(
	val id: OwnerId,
	val username: String,
	val password: String,
)

/** Users for tests, written straight into `users`. */
object TestUsers {
	/** The cheapest hash there is: it says itself how it was made. */
	private val encoder = BCryptPasswordEncoder(4)

	/** A user named [name] with a random suffix (names are unique), role USER and a hash that matches no password. */
	fun create(
		jdbc: JdbcTemplate,
		name: String,
	): OwnerId = insert(jdbc, unique(name), "-", Role.USER, mustChangePassword = true)

	/** As [create], with a password of their own, or a temporary one that has to be changed. */
	fun withPassword(
		jdbc: JdbcTemplate,
		name: String,
		role: Role = Role.USER,
		mustChangePassword: Boolean = false,
	): TestUser {
		val username = unique(name)
		val password = "password of $username"
		return TestUser(insert(jdbc, username, encoder.encode(password)!!, role, mustChangePassword), username, password)
	}

	private fun unique(name: String) = "$name-${System.nanoTime()}"

	private fun insert(
		jdbc: JdbcTemplate,
		username: String,
		hash: String,
		role: Role,
		mustChangePassword: Boolean,
	): OwnerId =
		OwnerId(
			checkNotNull(
				jdbc.queryForObject(
					"insert into users (username, password_hash, role, must_change_password) values (?, ?, ?, ?) returning id",
					Long::class.java,
					username,
					hash,
					role.name,
					mustChangePassword,
				),
			),
		)
}

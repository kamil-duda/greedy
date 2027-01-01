package org.kduda.greedy.app.accounts

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Duration
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Accounts in PostgreSQL, as the app's own role. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AccountRepositoryIT {
	@Autowired
	private lateinit var accounts: AccountRepository

	@Autowired
	private lateinit var logins: LoginRepository

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private fun unique(name: String) = "$name-${System.nanoTime()}"

	private fun inserted(
		name: String,
		role: Role = Role.USER,
	): OwnerId = accounts.insert(unique(name), "hash", role, mustChangePassword = true, createdBy = null)!!

	/** Seconds until the lock ends, or null. */
	private fun hash(id: OwnerId) =
		jdbc.queryForObject("select password_hash from users where id = ?", String::class.java, id.value)

	private fun lock(id: OwnerId): Double? =
		jdbc.queryForObject(
			"select extract(epoch from locked_until - now())::float8 from users where id = ?",
			Double::class.javaObjectType,
			id.value,
		)

	private fun endLock(id: OwnerId) = jdbc.update("update users set locked_until = now() where id = ?", id.value)

	@Test
	fun `the app starts with an admin`() {
		accounts.hasAdmin() shouldBe true
		logins.credentials("admin")?.account?.role shouldBe Role.ADMIN
	}

	@Test
	fun `an account is stored and found, and its name only once`() {
		val name = unique("stored")
		val admin = inserted("creator", Role.ADMIN)
		val id = accounts.insert(name, "hash", Role.USER, mustChangePassword = true, createdBy = admin)!!

		val account = accounts.find(id)!!
		account.username shouldBe name
		account.mustChangePassword shouldBe true
		account.isActive shouldBe true
		accounts.all() shouldContain account
		accounts.insert(name, "hash", Role.USER, mustChangePassword = true, createdBy = null) shouldBe null
		accounts.find(OwnerId(-1)) shouldBe null
		logins.credentials("no-such-name") shouldBe null
	}

	@Test
	fun `the fifth wrong password in a row locks the account, and each one after the lock twice as long`() {
		val id = inserted("locked")

		List(4) { logins.countAttempt(id)!!.run { inARow to lockedFor } } shouldBe (1..4).map { it to null }
		lock(id) shouldBe null
		logins.countAttempt(id)!!.run { inARow to lockedFor } shouldBe (5 to Duration.ofMinutes(1))
		lock(id)!! shouldBe (60.0 plusOrMinus 5.0)
		logins.countAttempt(id) shouldBe null

		for (seconds in listOf(120.0, 240.0, 480.0, 900.0, 900.0)) {
			endLock(id)
			logins.countAttempt(id)!!.lockedFor shouldBe Duration.ofSeconds(seconds.toLong())
			lock(id)!! shouldBe (seconds plusOrMinus 5.0)
		}
		jdbc.update("update users set failed_logins = 2000000, locked_until = null where id = ?", id.value)
		logins.countAttempt(id)!!.inARow shouldBe 2_000_001
		lock(id)!! shouldBe (900.0 plusOrMinus 5.0)

		logins.signedIn(id)
		lock(id) shouldBe null
		repeat(4) { logins.countAttempt(id)!!.lockedFor shouldBe null }
		lock(id) shouldBe null
	}

	@Test
	fun `attempts at the same time are all counted`() {
		val id = inserted("parallel")

		val counted = atOnce(20) { logins.countAttempt(id) }

		counted.filterNotNull().map { it.inARow }.sorted() shouldBe (1..5).toList()
	}

	@Test
	fun `a new password and a disabled account end the sessions, and a new password ends the lock`() {
		val id = inserted("changed")
		repeat(5) { logins.countAttempt(id) }

		accounts.changePassword(id, 0, "other") shouldBe 1
		lock(id) shouldBe null
		accounts.find(id)!!.mustChangePassword shouldBe false
		accounts.disable(id) shouldBe true
		accounts.find(id)!!.run { disabled to credentialsVersion } shouldBe (true to 2)
		accounts.enable(id)
		accounts.find(id)!!.isActive shouldBe true
		accounts.changePassword(OwnerId(-1), 0, "x") shouldBe null
		accounts.resetPassword(OwnerId(-1), "x") shouldBe false
	}

	@Test
	fun `a user's change that comes after an admin's changes nothing`() {
		val id = inserted("raced")

		accounts.resetPassword(id, "the admin's") shouldBe true

		accounts.changePassword(id, 0, "the user's") shouldBe null
		accounts.find(id)!!.mustChangePassword shouldBe true
		hash(id) shouldBe "the admin's"

		accounts.disable(id)
		accounts.changePassword(id, 2, "the user's") shouldBe null
	}

	@Test
	fun `two admins who disable each other leave one`() {
		repeat(50) {
			val pair = listOf(inserted("first", Role.ADMIN), inserted("second", Role.ADMIN))
			// the only two who can sign in
			val others =
				jdbc.queryForList(
					"update users set disabled = true where role = 'ADMIN' and not disabled and id not in (?, ?) returning id",
					Long::class.java,
					pair[0].value,
					pair[1].value,
				)
			try {
				val turns = pair.iterator()
				atOnce(2) { accounts.disable(synchronized(turns) { turns.next() }) }.count { it } shouldBe 1
				pair.count { accounts.find(it)!!.isActive } shouldBe 1
			} finally {
				others.forEach { accounts.enable(OwnerId(it!!)) }
			}
			pair.forEach { accounts.disable(it) }
		}
	}

	@Test
	fun `keys are random, and a user name in capitals is refused by the schema too`() {
		val owner = TestUsers.create(jdbc, "keys")
		val keys =
			List(2) {
				jdbc.queryForObject(
					"insert into datasets (owner_id, name, status) values (?, 'x.csv', 'READY') returning key::text",
					String::class.java,
					owner.value,
				)
			}
		keys.toSet().size shouldBe 2
		runCatching {
			accounts.insert("Ewa", "hash", Role.USER, mustChangePassword = true, createdBy = null)
		}.isFailure shouldBe
			true
	}

	/** What [count] threads that start together get from [block]. */
	private fun <T> atOnce(
		count: Int,
		block: () -> T,
	): List<T> {
		val barrier = CyclicBarrier(count)
		return Executors.newFixedThreadPool(count).use { pool ->
			val results: List<Future<T>> =
				List(count) {
					pool.submit<T> {
						barrier.await()
						block()
					}
				}
			results.map { it.get() }
		}
	}

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}

package org.kduda.greedy.app.accounts

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.datasets.DatasetDeleted
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.dao.DataIntegrityViolationException

class AccountDeletionTest {
	private val admin = OwnerId(1)
	private val ewa = account(2, "ewa")
	private val accounts =
		mockk<AccountRepository> {
			every { find(ewa.id) } returns ewa
			every { markDeleting(ewa.id) } returns true
		}
	private val leaving = mockk<LeavingAccounts>(relaxed = true)
	private val datasets = mockk<DatasetDeletion>(relaxed = true)
	private val security = mockk<SecurityLog>(relaxed = true)
	private val deletion = AccountDeletion(accounts, leaving, datasets, security)

	private fun refusal(block: () -> Unit) = shouldThrow<AccountRefused>(block).problem

	@Test
	fun `an account is marked first, then its data goes, then the account`() {
		deletion.request(admin, ewa.id, " Ewa ")

		verifyOrder {
			accounts.markDeleting(ewa.id)
			datasets.requestAll(ewa.id)
			leaving.remove(ewa.id)
		}
		verify(exactly = 1) { security.deletionAsked(admin, ewa.id) }
	}

	@Test
	fun `nothing happens without the right name, to the own account, or to the last admin`() {
		refusal { deletion.request(admin, ewa.id, "") } shouldBe NotConfirmed
		refusal { deletion.request(admin, ewa.id, "ewa2") } shouldBe NotConfirmed
		refusal { deletion.request(ewa.id, ewa.id, "ewa") } shouldBe NotYourself
		every { accounts.find(OwnerId(9)) } returns null
		shouldThrow<NotFound> { deletion.request(admin, OwnerId(9), "x") }
		verify(exactly = 0) { accounts.markDeleting(any()) }

		every { accounts.markDeleting(ewa.id) } returns false
		refusal { deletion.request(admin, ewa.id, "ewa") } shouldBe LastAdmin
		verify(exactly = 0) { datasets.requestAll(any()) }
		verify(exactly = 0) { security.deletionAsked(any(), any()) }
	}

	@Test
	fun `the account goes with the last of its files`() {
		every { leaving.remove(ewa.id) } returnsMany listOf(false, true)
		repeat(2) { deletion.on(DatasetDeleted(ewa.id)) }

		verify(exactly = 2) { leaving.remove(ewa.id) }
		verify(exactly = 1) { security.deleted(ewa.id) }
		verify(exactly = 0) { datasets.requestAll(any()) }
	}

	@Test
	fun `deletions that have not ended go on, also after one that fails`() {
		every { leaving.all() } returns listOf(OwnerId(3), OwnerId(4))
		every { leaving.remove(OwnerId(3)) } throws DataIntegrityViolationException("a file came late")

		deletion.recheck()

		verify { datasets.requestAll(OwnerId(4)) }
		verify { leaving.remove(OwnerId(4)) }
	}
}

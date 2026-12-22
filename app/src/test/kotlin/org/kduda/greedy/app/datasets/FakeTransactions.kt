package org.kduda.greedy.app.datasets

import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.TransactionCallback
import org.springframework.transaction.support.TransactionOperations

/** Runs each action at once, with [status] as its transaction. */
class FakeTransactions(
	private val status: TransactionStatus,
) : TransactionOperations {
	override fun <T> execute(action: TransactionCallback<T>): T = action.doInTransaction(status)
}

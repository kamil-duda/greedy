package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.domain.OwnerId
import java.time.Instant

/** What a user may do besides their own work: an ADMIN manages the accounts. */
enum class Role { ADMIN, USER }

/** A user as the app sees them; the password's hash stays in [AccountRepository]. */
data class Account(
	val id: OwnerId,
	val username: String,
	val role: Role,
	/** The password is a temporary one: nothing works until the user has chosen their own. */
	val mustChangePassword: Boolean,
	val disabled: Boolean,
	/** The user's data is being removed, and the account goes with it. */
	val deleting: Boolean,
	/** Goes up when open sessions must end. */
	val credentialsVersion: Int,
	val createdAt: Instant,
) {
	/** Whether the user may sign in and go on working. */
	val isActive: Boolean get() = !disabled && !deleting
}

/** Why a change to an account is refused: a stable [code] with its [args], for the text shown to the user. */
sealed interface AccountProblem {
	val code: String
	val args: List<String> get() = emptyList()
}

data object BadName : AccountProblem {
	override val code = "bad-name"
}

data object NameTaken : AccountProblem {
	override val code = "name-taken"
}

/** Admins change others' accounts; their own could lock them out. */
data object NotYourself : AccountProblem {
	override val code = "not-yourself"
}

data object LastAdmin : AccountProblem {
	override val code = "last-admin"
}

data object WrongPassword : AccountProblem {
	override val code = "wrong-password"
}

data object SamePassword : AccountProblem {
	override val code = "same-password"
}

/** The name typed to confirm a deletion is not the account's. */
data object NotConfirmed : AccountProblem {
	override val code = "not-confirmed"
}

/** The new password was typed twice, and differently. */
data object NotRepeated : AccountProblem {
	override val code = "not-repeated"
}

data class PasswordTooShort(
	val minimum: Int,
) : AccountProblem {
	override val code = "password-too-short"
	override val args = listOf("$minimum")
}

/** Longer than bcrypt takes, which counts bytes: letters such as `ą` take two. */
data object PasswordTooLong : AccountProblem {
	override val code = "password-too-long"
}

/** Refuses a change to an account because of [problem]. */
class AccountRefused(
	val problem: AccountProblem,
) : RuntimeException(problem.code)

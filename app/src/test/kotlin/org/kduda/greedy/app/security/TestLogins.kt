package org.kduda.greedy.app.security

import org.kduda.greedy.app.accounts.Account
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.test.web.servlet.request.RequestPostProcessor

/** A MockMvc request in a session of [account]. */
fun signedIn(account: Account): RequestPostProcessor = authentication(PasswordLogin.authenticated(account))

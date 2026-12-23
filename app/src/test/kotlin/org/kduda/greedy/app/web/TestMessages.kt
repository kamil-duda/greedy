package org.kduda.greedy.app.web

import org.springframework.context.support.ResourceBundleMessageSource

/** The app's sentences without the app. */
fun testMessages() =
	ResourceBundleMessageSource().apply {
		setBasename("messages")
		// as Spring Boot sets it; Java keeps what is read first for every test in this process
		setDefaultEncoding("UTF-8")
	}

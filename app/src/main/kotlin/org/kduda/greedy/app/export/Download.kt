package org.kduda.greedy.app.export

import java.io.OutputStream

/** A file for a user: the headers it is sent with, and its content, written when asked for. */
data class Download(
	val fileName: String,
	val contentType: String,
	/** The `Content-Disposition` header with [fileName]. */
	val contentDisposition: String,
	/** Streams the content, UTF-8, and leaves the stream open. */
	val writeTo: (OutputStream) -> Unit,
)

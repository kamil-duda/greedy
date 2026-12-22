package org.kduda.greedy.app.export

import org.springframework.http.ContentDisposition

/** File names of downloads. They contain the upload's name, so whatever its user typed. */
object DownloadNames {
	private val UNSAFE = Regex("[/\\\\\"\\x00-\\x1F\\x7F]")

	/** [name] with `_` for every path separator, double quote and control character. */
	fun safe(name: String): String = name.replace(UNSAFE, "_")

	/** The `Content-Disposition` header of a download saved as [fileName], encoded per RFC 6266. */
	fun contentDisposition(fileName: String): String =
		ContentDisposition
			.attachment()
			.filename(fileName, Charsets.UTF_8)
			.build()
			.toString()
}

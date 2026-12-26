// Reads the beginning of a CSV file as the server will read all of it, to show what is in it and what is wrong with it
// before it is sent. It reports only what the server would refuse too; what the beginning does not tell, it leaves out.
globalThis.Csv = (() => {
	"use strict";

	// As much as the server allows for the header
	const LIMIT = 1024 * 1024;
	const MIN_COLUMNS = 2;
	const PREVIEWED_ROWS = 5;
	const NAMED = 3;
	const OTHER_SEPARATORS = [";", "\t", "|"];

	class Problem extends Error {
		constructor(code, ...args) {
			super(code);
			this.code = code;
			this.args = args.map(String);
		}
	}

	/** Where a number of bytes stops being UTF-8, or their number. The last character may be cut off. */
	const validLength = (bytes, complete) => {
		const isValid = (length) => {
			try {
				new TextDecoder("utf-8", { fatal: true }).decode(bytes.subarray(0, length), { stream: length < bytes.length || !complete });
				return true;
			} catch {
				return false;
			}
		};
		if (isValid(bytes.length)) return bytes.length;
		let [valid, invalid] = [0, bytes.length];
		while (invalid - valid > 1) {
			const middle = (valid + invalid) >> 1;
			if (isValid(middle)) valid = middle;
			else invalid = middle;
		}
		return valid;
	};

	const lineAt = (text) => 1 + (text.match(/\r\n|\r|\n/g)?.length ?? 0);

	/**
	 * The records of RFC 4180 CSV with the line each starts on, blank lines skipped. In a text that is only a beginning,
	 * the last record may go on, so it is left out.
	 */
	function* records(text, complete) {
		let at = 0;
		let line = 1;
		const lineBreak = () => {
			if (text[at] !== "\r" && text[at] !== "\n") return false;
			at += text[at] === "\r" && text[at + 1] === "\n" ? 2 : 1;
			line++;
			return true;
		};
		const quoted = (start) => {
			let value = "";
			at++;
			for (;;) {
				if (at >= text.length) return null;
				if (text[at] === '"') {
					if (text[at + 1] !== '"') break;
					value += '"';
					at += 2;
				} else {
					const before = at;
					if (!lineBreak()) at++;
					value += text.slice(before, at);
				}
			}
			at++;
			if (at < text.length && !",\r\n".includes(text[at])) throw new Problem("malformed-csv", start);
			return value;
		};
		const plain = () => {
			const before = at;
			while (at < text.length && !",\r\n".includes(text[at])) at++;
			return text.slice(before, at);
		};
		while (at < text.length) {
			if (lineBreak()) continue;
			const start = line;
			const fields = [];
			for (;;) {
				const value = text[at] === '"' ? quoted(start) : plain();
				if (value === null) {
					if (complete) throw new Problem("malformed-csv", start);
					return;
				}
				fields.push(value);
				if (text[at] !== ",") break;
				at++;
			}
			if (at >= text.length && !complete) return;
			lineBreak();
			yield { line: start, fields };
		}
	}

	const checkNames = (columns) => {
		if (columns.length < MIN_COLUMNS) {
			const other = OTHER_SEPARATORS.find((separator) => columns[0]?.includes(separator));
			throw other ? new Problem("other-separator", other === "\t" ? "Tab" : other) : new Problem("too-few-columns", columns.length);
		}
		const unnamed = columns.flatMap((name, index) => (name === "" ? [index + 1] : []));
		if (unnamed.length > 1) throw new Problem("unnamed-columns", unnamed.length, ...unnamed.slice(0, NAMED));
		const seen = new Set();
		const repeated = new Set(columns.filter((name) => seen.size === seen.add(name).size));
		if (repeated.size > 0) throw new Problem("duplicate-column-names", ...repeated);
	};

	const read = (text, complete) => {
		const found = records(text, complete);
		const header = found.next();
		if (header.done) {
			if (complete) throw new Problem("empty-file");
			return { columns: [], rows: [] };
		}
		const columns = header.value.fields;
		const following = () => {
			try {
				return { record: found.next() };
			} catch (problem) {
				return { problem };
			}
		};
		const first = following();
		if (first.record?.done && complete) throw new Problem("header-only");
		checkNames(columns);
		const rows = [];
		for (let next = first; !next.record?.done; next = following()) {
			if (next.problem) throw next.problem;
			const { line, fields } = next.record.value;
			if (fields.length !== columns.length) throw new Problem("ragged-row", line, fields.length, columns.length);
			if (rows.length < PREVIEWED_ROWS) rows.push(fields);
		}
		return { columns, rows };
	};

	/** The columns and first rows of a file, or the code of a problem with its arguments. */
	const preview = async (file) => {
		const all = new Uint8Array(await file.slice(0, LIMIT).arrayBuffer());
		const bytes = all[0] === 0xef && all[1] === 0xbb && all[2] === 0xbf ? all.subarray(3) : all;
		const complete = file.size <= LIMIT;
		const valid = validLength(bytes, complete);
		// a byte order mark that is left is a part of the first name
		const text = new TextDecoder("utf-8", { ignoreBOM: true }).decode(bytes.subarray(0, valid), { stream: true });
		const nul = text.indexOf("\0");
		try {
			if (nul >= 0) {
				read(text.slice(0, nul), false);
				throw new Problem("nul-character", lineAt(text.slice(0, nul)));
			}
			const beginning = read(text, complete && valid === bytes.length);
			if (valid < bytes.length) throw new Problem("not-utf8", lineAt(text));
			return beginning;
		} catch (problem) {
			if (problem instanceof Problem) return { problem: problem.code, args: problem.args };
			throw problem;
		}
	};

	return { preview };
})();

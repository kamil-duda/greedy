// The first page: a file is checked and sent as soon as it is chosen, and the search starts when "Find rules" is pressed,
// be the file complete or not. Whatever is written on the page comes from the server, in the form's data- attributes.
(() => {
	"use strict";

	const PREVIEWED_COLUMNS = 20;
	const PREVIEWED_LETTERS = 200;
	/** A sentence about names says a few of them, cut where they are long, and counts the others. */
	const SENT_ARGUMENTS = 4;
	const SENT_LETTERS = 101;
	const UNAUTHORIZED = 401;
	const FORBIDDEN = 403;
	const NOT_FOUND = 404;
	const TOO_LARGE = 413;
	/** The names that the server takes for data files of RSES. */
	const RSES_FILE = /\.tab$/i;
	/** The answers after which trying again makes sense, besides those of a server in trouble: another request was first. */
	const BUSY = [409, 423];

	const form = document.getElementById("upload");
	const part = (name) => document.getElementById(name);
	const input = part("file");
	const say = form.dataset;

	/** The file on its way: its upload, its key at the server, whether it has arrived, whether a search in it has been asked
	    for, and the address of that search. */
	let current = null;
	/** How many files have been chosen or dismissed: an answer about an earlier one comes too late. */
	let choices = 0;

	const show = (name, visible = true) => {
		part(name).hidden = !visible;
	};

	const tell = (name, text) => {
		part(name).textContent = text;
		show(name, text !== "");
	};

	// ---- The token and the login

	const token = () => document.querySelector("meta[name=csrf-token]").content;

	/** Asks for this page again and takes the token of the session there is now. False when nobody is signed in, null when
	    the server does not answer. */
	const renewToken = async () => {
		const answer = await fetch(window.location.pathname, { headers: { "HX-Request": "true" } }).catch(() => null);
		if (!answer?.ok) return answer?.status === UNAUTHORIZED ? false : null;
		const page = new DOMParser().parseFromString(await answer.text(), "text/html");
		const renewed = page.querySelector("meta[name=csrf-token]").content;
		document.querySelector("meta[name=csrf-token]").content = renewed;
		for (const field of document.querySelectorAll("input[name=_csrf]")) field.value = renewed;
		return true;
	};

	// ---- What is in the file

	const short = (text) => {
		const letters = [...text.slice(0, 2 * PREVIEWED_LETTERS + 1)];
		return letters.length > PREVIEWED_LETTERS ? `${letters.slice(0, PREVIEWED_LETTERS).join("")}…` : text;
	};

	const row = (cells, tag) => {
		const line = document.createElement("tr");
		for (const text of cells.slice(0, PREVIEWED_COLUMNS)) {
			const cell = document.createElement(tag);
			cell.textContent = short(text);
			line.append(cell);
		}
		if (cells.length > PREVIEWED_COLUMNS) line.append(document.createElement(tag));
		if (cells.length > PREVIEWED_COLUMNS) line.lastChild.textContent = "…";
		return line;
	};

	const showPreview = ({ columns, rows }) => {
		part("preview-head").replaceChildren(row(columns, "th"));
		part("preview-body").replaceChildren(...rows.map((cells) => row(cells, "td")));
		tell("preview-columns", say.columns.replace("{0}", new Intl.NumberFormat(document.documentElement.lang).format(columns.length)));
		show("preview", columns.length > 0);
	};

	/** The sentence for a problem that was found here, as the server would say it. */
	const sentence = async ({ problem, args }) => {
		const letters = (value) => [...value.slice(0, 2 * SENT_LETTERS)].slice(0, SENT_LETTERS).join("");
		const some = args.slice(0, SENT_ARGUMENTS).map((value) => ["args", letters(value)]);
		const query = new URLSearchParams([["code", problem], ["count", args.length], ...some]);
		const answer = await fetch(`${say.problem}?${query}`, { headers: { "HX-Request": "true" } }).catch(() => null);
		return answer?.ok ? answer.text() : say.failed;
	};

	// ---- Sending

	const timeLeft = (seconds) => {
		if (seconds < 60) return `${Math.max(1, Math.round(seconds))} s`;
		if (seconds < 3600) return `${Math.round(seconds / 60)} min`;
		const hours = new Intl.NumberFormat(document.documentElement.lang, { minimumFractionDigits: 1, maximumFractionDigits: 1 });
		return `${hours.format(seconds / 3600)} h`;
	};

	/** For those who listen to the page: the text beside the bar changes many times a second. */
	const announce = (text) => {
		if (part("announced").textContent !== text) part("announced").textContent = text;
	};

	const progress = (file, sent, total) => {
		const now = performance.now();
		file.since ??= { time: now, sent };
		const speed = (sent - file.since.sent) / (now - file.since.time);
		const percent = total === 0 ? 100 : Math.floor((sent / total) * 100);
		part("progress").value = percent;
		const quarter = percent - (percent % 25);
		if (quarter > 0 && quarter < 100) announce(`${quarter}%`);
		const left = speed > 0 ? timeLeft((total - sent) / speed / 1000) : "…";
		part("state").textContent = say.sending.replace("{0}", percent).replace("{1}", left);
	};

	const pause = (text, login) => {
		tell("paused-text", text);
		show("login", login);
		show("paused");
		show("sending", false);
	};

	/** Goes on with [next] when somebody is signed in, and says otherwise why not. */
	const whenSignedIn = async (next) => {
		const signedIn = await renewToken();
		if (signedIn) return next();
		return signedIn === null ? pause(say.interrupted, false) : pause(say.loggedOut, true);
	};

	/** Opens another page, which has nothing to do with this file any more: no question whether to leave. */
	const leave = (address) => {
		current = null;
		window.location.assign(address);
	};

	const refuse = (text) => {
		current = null;
		tell("problem", text);
		announce("");
		show("sending", false);
		show("paused", false);
		show("preview", false);
		show("chosen", false);
		show("waiting", false);
		show("choose");
		part("find").disabled = true;
		input.value = "";
	};

	const failed = async (file, error) => {
		if (file !== current) return;
		const status = file.refusal ?? error.originalResponse?.getStatus();
		file.refusal = null;
		file.since = null;
		if (status === UNAUTHORIZED) pause(say.loggedOut, true);
		else if (status === FORBIDDEN && !file.renewed) {
			// another login in this browser has made a new token
			await whenSignedIn(() => {
				file.renewed = true;
				if (file === current) send(file);
			});
		} else if (status === TOO_LARGE) refuse(error.originalResponse.getBody() || say.tooLarge);
		// the server has read the header and refused it, or somebody has deleted the file: its page says so
		else if (status === NOT_FOUND && file.key) leave(say.file.replace("KEY", file.key));
		else pause(say.interrupted, false);
	};

	const arrived = (file) => {
		if (file !== current) return;
		file.arrived = true;
		part("progress").value = 100;
		part("state").textContent = say.arrived;
		announce(say.arrived);
		if (file.result) leave(file.result);
	};

	/** Whether the same request may get another answer: not when the server has refused it. */
	const passing = (error) => {
		const status = error.originalResponse?.getStatus() ?? 0;
		return navigator.onLine && (status < 400 || status >= 500 || BUSY.includes(status));
	};

	const send = (file) => {
		show("paused", false);
		show("sending");
		file.upload.options.headers = { "X-CSRF-TOKEN": token() };
		file.upload.start();
	};

	const start = async (chosen) => {
		const file = { arrived: false, key: null, refusal: null, wanted: false, result: null };
		file.upload = new tus.Upload(chosen, {
			endpoint: say.endpoint,
			chunkSize: Number(say.chunk),
			metadata: { filename: chosen.name },
			removeFingerprintOnSuccess: true,
			onShouldRetry: (error) => file.refusal === null && passing(error),
			onAfterResponse: (_, response) => {
				file.key = response.getHeader("Greedy-File") ?? file.key;
				// from now on a search has a file to be about
				if (file.key && file === current && !file.result) part("find").disabled = false;
				// its header is refused: the upload is gone, and the file's page says why
				const status = response.getHeader("Greedy-Refused") ? NOT_FOUND : response.getStatus();
				if (status === UNAUTHORIZED || status === FORBIDDEN || (status === NOT_FOUND && file.key)) {
					file.refusal = status;
					// the library would forget the upload and begin a new one
					throw new Error("refused");
				}
				file.renewed &&= status >= 400;
			},
			onProgress: (sent, total) => file === current && progress(file, sent, total),
			onSuccess: () => arrived(file),
			onError: (error) => failed(file, error),
		});
		current = file;
		const [previous] = await file.upload.findPreviousUploads();
		if (previous) file.upload.resumeFromPreviousUpload(previous);
		if (file === current) send(file);
	};

	const choose = async (chosen) => {
		const choice = ++choices;
		tell("problem", "");
		show("choose", false);
		show("chosen");
		part("chosen-name").textContent = chosen.name;
		part("state").textContent = say.checking;
		announce(say.checking);
		show("sending");
		if (chosen.size > Number(say.largest)) return refuse(say.tooLarge);
		let found;
		try {
			// a file of RSES is looked into by the server, as soon as its first part has arrived
			found = RSES_FILE.test(chosen.name) ? { columns: [], rows: [] } : await Csv.preview(chosen);
		} catch {
			found = null;
		}
		const verdict = found ? found.problem && (await sentence(found)) : say.unreadable;
		if (choice !== choices) return undefined;
		if (verdict) return refuse(verdict);
		showPreview(found);
		return start(chosen);
	};

	const discard = () => {
		choices++;
		current?.upload.abort(!current.arrived).catch(() => {});
		refuse("");
	};

	// ---- Finding rules

	/** Asks for the search, which waits at the server until the file has arrived. */
	const find = async () => {
		const file = current;
		const post = () =>
			fetch(say.search.replace("KEY", file.key), {
				method: "POST",
				headers: { "X-CSRF-TOKEN": token(), "HX-Request": "true" },
				body: new URLSearchParams({ mode: form.elements.mode.value, heuristic: form.elements.heuristic.value }),
			});
		let answer = await post();
		if (answer.status === FORBIDDEN && (await renewToken())) answer = await post();
		if (answer.status === UNAUTHORIZED) return pause(say.loggedOut, true);
		if (answer.ok && new URL(answer.url).pathname.startsWith("/results/")) {
			file.result = answer.url;
			if (file !== current) return undefined;
			return file.arrived ? leave(file.result) : tell("waiting", say.waiting);
		}
		file.wanted = false;
		const page = new DOMParser().parseFromString(await answer.text(), "text/html");
		if (file !== current) return undefined;
		// a limit: the page it leads to says which
		const limit = page.querySelector("[role=alert]")?.textContent.trim();
		if (limit) return tell("problem", limit);
		// the file has been refused or deleted since: its page says so
		if (answer.ok || answer.status === NOT_FOUND) return leave(say.file.replace("KEY", file.key));
		return tell("problem", say.failed);
	};

	const search = async () => {
		if (!current?.key || current.result) return;
		tell("problem", "");
		part("find").disabled = true;
		current.wanted = true;
		try {
			await find();
		} catch {
			tell("problem", say.failed);
		}
		part("find").disabled = Boolean(!current || current.result);
	};

	form.addEventListener("submit", (event) => {
		event.preventDefault();
		search();
	});

	input.addEventListener("change", () => input.files[0] && choose(input.files[0]));
	part("other").addEventListener("click", discard);
	part("continue").addEventListener("click", () =>
		whenSignedIn(() => {
			if (!current) return undefined;
			show("paused", false);
			show("sending");
			if (!current.arrived) send(current);
			return current.wanted ? search() : undefined;
		}));

	// A file can be dropped on the field; elsewhere the browser would open it instead of this page
	const area = part("choose");
	for (const type of ["dragover", "drop"]) window.addEventListener(type, (event) => event.preventDefault());
	area.addEventListener("dragover", () => area.classList.add("border-primary"));
	area.addEventListener("dragleave", () => area.classList.remove("border-primary"));
	area.addEventListener("drop", (event) => {
		area.classList.remove("border-primary");
		const [dropped] = event.dataTransfer.files;
		if (dropped) choose(dropped);
	});

	// Leaving stops the sending; it goes on when the same file is chosen again
	window.addEventListener("beforeunload", (event) => {
		if (current && !current.arrived) event.preventDefault();
	});
})();

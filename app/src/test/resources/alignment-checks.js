// Looks for things that stand one under another and do not line up. Gives a list of what is wrong.
// Two edges are the same, to a pixel, or clearly apart, as an indent is: what is between looks like a mistake.
() => {
	const SAME = 1;
	const INDENT = 20;
	const wrong = [];
	const wide = document.documentElement.clientWidth >= 768;
	const visible = (element) => element.checkVisibility({ opacityProperty: true, visibilityProperty: true });
	/** Whether only a screen reader finds the element. */
	const tiny = (element) => element && (element.getBoundingClientRect().width <= SAME || tiny(element.parentElement));
	const describe = (text) => `"${text.trim().replace(/\s+/g, " ").slice(0, 40)}"`;
	const drawn = (color) => !/^(transparent|rgba\(.*, 0\)|.*\/ 0\))$/.test(color);

	/** Whether an element is seen as a box of its own: a button, a field, a cell of a rule, a sheet. */
	const boxed = (element) => {
		const style = getComputedStyle(element);
		return element.matches("input, select, progress") || drawn(style.backgroundColor) ||
			(parseFloat(style.borderLeftWidth) > 0 && drawn(style.borderLeftColor));
	};
	/** What one sees of an element: its boxes and, outside of them, each line of its text, without the space around. */
	const pieces = (element) => {
		const found = [];
		const add = (rect, name, node) => {
			if (rect.width > SAME && rect.height > SAME) found.push({ left: rect.left, right: rect.right, top: rect.top, bottom: rect.bottom, name, node });
		};
		const look = (node) => {
			if (node.nodeType === Node.TEXT_NODE && node.textContent.trim()) {
				const range = document.createRange();
				range.selectNodeContents(node);
				for (const rect of range.getClientRects()) add(rect, describe(node.textContent), node.parentElement);
			} else if (node.nodeType === Node.ELEMENT_NODE && visible(node) && node.getBoundingClientRect().width > SAME) {
				if (node !== element && node.matches("dialog, .dropdown-content")) return;
				if (node !== element && boxed(node)) add(node.getBoundingClientRect(), `<${node.tagName.toLowerCase()}> ${describe(node.textContent)}`, node);
				else node.childNodes.forEach(look);
			}
		};
		look(element);
		return found;
	};
	const left = (parts) => Math.min(...parts.map((part) => part.left));
	const right = (parts) => Math.max(...parts.map((part) => part.right));
	/** The pieces that begin a line: nothing is to the left of them. */
	const first = (parts) => parts.filter((part) =>
		!parts.some((other) => other.left < part.left - SAME && other.top < part.bottom - SAME && other.bottom > part.top + SAME));
	const compare = (where, parts, edge) => {
		const sorted = [...parts].sort((a, b) => a[edge] - b[edge]);
		for (const [i, part] of sorted.entries()) {
			const before = sorted[i - 1];
			const gap = before ? part[edge] - before[edge] : 0;
			if (gap > SAME && gap < INDENT) wrong.push(`${where}: ${part.name} is ${gap.toFixed(1)} px beside ${before.name} (${edge})`);
		}
	};
	const equal = (where, a, b) => {
		if (Math.abs(a - b) > SAME) wrong.push(`${where}: ${(a - b).toFixed(1)} px off`);
	};

	// Rules that are listed begin where the text around them does
	for (const list of document.querySelectorAll("ul.rules")) equal("a list of rules", left(pieces(list)), left(pieces(list.previousElementSibling)));

	// What is in a sheet, or on the page itself, begins at one edge
	const main = document.querySelector("main");
	for (const area of new Set([main, ...document.querySelectorAll(".sheet, .help-text section")])) {
		if (visible(area)) compare(area.className || "main", first(pieces(area)), "left");
	}
	compare("sheets", pieces(main).filter((part) => part.node.matches(".sheet, pre")), "right");

	// The header ends where the page does
	const content = document.querySelector("#content");
	const space = parseFloat(getComputedStyle(content).paddingLeft);
	const page = { left: content.getBoundingClientRect().left + space, right: content.getBoundingClientRect().right - space };
	const [title, ...others] = document.querySelector("header > div").children;
	const settings = pieces(others.at(-1));
	equal("the header's start", left(pieces(title)), page.left);
	equal("the header's end", right(settings), page.right);
	if (Math.min(...settings.map((part) => part.top)) > Math.max(...pieces(title).map((part) => part.bottom)) && !wide) {
		equal("the header's last line", left(settings), page.left);
	}

	// Links and heads that stand side by side do not run into each other
	const words = [...document.querySelectorAll("a, button, summary, th")]
		.filter((element) => visible(element) && !element.closest(".dropdown-content") && !tiny(element))
		.flatMap((element) => pieces(element).map((part) => ({ ...part, element })));
	for (const a of words) {
		for (const b of words) {
			const line = a.top < b.bottom - SAME && b.top < a.bottom - SAME;
			const apart = b.left - a.right;
			if (line && !a.element.contains(b.element) && !b.element.contains(a.element) && b.left > a.left && apart < 4) wrong.push(`${a.name} runs into ${b.name}`);
		}
	}

	// A menu that is open is on the screen
	for (const menu of document.querySelectorAll("details[open] > .dropdown-content")) {
		const box = menu.getBoundingClientRect();
		if (box.left < 0 || box.right > document.documentElement.clientWidth) wrong.push(`a menu is cut off: ${describe(menu.textContent)}`);
	}

	if (wide) {
		// A column of numbers ends under its head, so that digits stand under digits; every other column begins under it
		for (const table of document.querySelectorAll("table")) {
			if (!visible(table)) continue;
			const [heads, ...rows] = [...table.rows].map((row) => [...row.cells]);
			for (const cells of [heads, ...rows]) {
				const ends = cells.map((cell) => cell.getBoundingClientRect().bottom);
				equal(`the line under ${describe(cells[0].textContent)}`, Math.max(...ends), Math.min(...ends));
			}
			for (const cells of rows.filter((row) => row.length === heads.length)) {
				for (const [i, cell] of cells.entries()) {
					const [head, inside] = [pieces(heads[i]), pieces(cell)];
					if (!head.length || !inside.length) continue;
					const number = /^[\d\s.,–;]+$/.test(cell.textContent) && !cell.querySelector("progress");
					const where = `under ${describe(heads[i].textContent)}: ${describe(cell.textContent)}`;
					if (number) equal(`${where} (right)`, right(inside), right(head));
					else equal(`${where} (left)`, left(inside), left(head));
				}
			}
		}
		// The decisions of rules that are listed stand in a column
		for (const list of document.querySelectorAll(".rules")) {
			const decisions = [...list.querySelectorAll(".cell-decision")].map((cell) => cell.getBoundingClientRect().left);
			equal("decisions in a list of rules", Math.max(...decisions), Math.min(...decisions));
		}
		if (document.querySelectorAll(".cell-decision").length > 2 && !document.querySelector(".rules")) wrong.push("rules are not listed in columns");
	}
	return [...new Set(wrong)];
}

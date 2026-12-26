// What every page needs: htmx's requests with the CSRF token, menus that close, dialogs in older browsers, copying.
(() => {
	"use strict";

	const UNAUTHORIZED = 401;
	const NOT_FOUND = 404;
	/** Milliseconds between emptying a place that is read out and filling it: the same sentence twice is not news. */
	const A_MOMENT = 100;

	document.addEventListener("htmx:configRequest", (event) => {
		event.detail.headers["X-CSRF-TOKEN"] = document.querySelector("meta[name=csrf-token]").content;
	});

	// The rules of a result are replaced on the page when somebody asks for others. The pages that ask for themselves
	// say nothing when an answer fails: they ask again.
	const isAboutRules = (event) => event.detail.target?.id === "rules";
	const showTrouble = (visible) => {
		document.getElementById("rules-trouble").hidden = !visible;
	};

	document.addEventListener("htmx:beforeRequest", (event) => isAboutRules(event) && showTrouble(false));

	document.addEventListener("htmx:afterSettle", (event) => {
		if (!isAboutRules(event)) return;
		const rules = document.getElementById("rules");
		const shown = document.getElementById("rules-shown");
		shown.textContent = "";
		setTimeout(() => {
			shown.textContent = rules.dataset.shown;
		}, A_MOMENT);
		// the link that was followed is gone; in the form the keyboard stays where it was
		if (["next", "first"].includes(event.detail.requestConfig.elt.id)) rules.querySelector("h2").focus({ preventScroll: true });
	});

	// The session has ended, or the result is gone: opening the page again leads to the login page, and from there back to
	// this one, or says that there is no such page
	document.addEventListener("htmx:responseError", (event) => {
		const { status } = event.detail.xhr;
		if (status === UNAUTHORIZED || (status === NOT_FOUND && isAboutRules(event))) window.location.reload();
		else if (isAboutRules(event)) showTrouble(true);
	});

	for (const type of ["htmx:sendError", "htmx:timeout"]) {
		document.addEventListener(type, (event) => isAboutRules(event) && showTrouble(true));
	}

	// A menu closes when something else is clicked, or with Escape
	const closeMenus = (except) => {
		for (const menu of document.querySelectorAll("details.dropdown[open]")) {
			if (!menu.contains(except)) menu.open = false;
		}
	};
	document.addEventListener("click", (event) => closeMenus(event.target));
	document.addEventListener("keydown", (event) => {
		const menu = event.key === "Escape" && document.activeElement?.closest("details.dropdown[open]");
		if (menu) {
			menu.open = false;
			menu.querySelector("summary").focus();
		}
	});

	// command="show-modal" works by itself in browsers from 2025 on
	if (!("commandForElement" in HTMLButtonElement.prototype)) {
		document.addEventListener("click", (event) => {
			const button = event.target.closest("button[command=show-modal]");
			if (button) document.getElementById(button.getAttribute("commandfor")).showModal();
		});
	}

	// Browsers copy only on https and on localhost; elsewhere the button stays hidden
	if (navigator.clipboard) {
		for (const button of document.querySelectorAll("button[data-copy]")) {
			button.hidden = false;
			button.addEventListener("click", async () => {
				await navigator.clipboard.writeText(document.getElementById(button.dataset.copy).textContent);
				button.textContent = button.dataset.done;
			});
		}
	}
})();

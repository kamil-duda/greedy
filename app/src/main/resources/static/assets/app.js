// What every page needs: htmx's requests with the CSRF token, menus that close, dialogs in older browsers, copying.
(() => {
	"use strict";

	const UNAUTHORIZED = 401;

	document.addEventListener("htmx:configRequest", (event) => {
		event.detail.headers["X-CSRF-TOKEN"] = document.querySelector("meta[name=csrf-token]").content;
	});

	// The session has ended: opening the page again leads to the login page, and from there back to this one
	document.addEventListener("htmx:responseError", (event) => {
		if (event.detail.xhr.status === UNAUTHORIZED) window.location.reload();
	});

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

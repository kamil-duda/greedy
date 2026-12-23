// What every page needs: htmx's requests with the CSRF token, and the way to the login once the session has ended.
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
})();

// Looks at the page as people with a small screen, weak eyes or only a keyboard would. Gives a list of what is wrong.
() => {
	// a menu or dialog that is still fading in cannot be judged; what never ends refuses to finish
	for (const animation of document.getAnimations()) {
		try {
			animation.finish();
		} catch {
			animation.cancel();
		}
	}
	const wrong = [];
	const visible = (element) => element.checkVisibility({ opacityProperty: true, visibilityProperty: true });
	const describe = (element) => `<${element.tagName.toLowerCase()}${element.id ? ` id=${element.id}` : ""}> ${element.textContent.trim().slice(0, 40)}`;

	const root = document.documentElement;
	if (root.scrollWidth > root.clientWidth) {
		const wide = [...document.querySelectorAll("body *")].filter((e) => visible(e) && e.getBoundingClientRect().right > root.clientWidth + 1);
		wrong.push(`scrolls sideways: ${root.scrollWidth} in ${root.clientWidth}, because of ${wide.slice(0, 3).map(describe)}`);
	}

	const named = (element) =>
		element.getAttribute("aria-label") || element.labels?.length || element.textContent.trim() ||
		document.getElementById(element.getAttribute("aria-labelledby"))?.textContent.trim();
	for (const control of document.querySelectorAll("a, button, summary, select, textarea, input:not([type=hidden])")) {
		if (visible(control) && !named(control)) wrong.push(`has no name: ${control.outerHTML.slice(0, 100)}`);
	}

	const canvas = new OffscreenCanvas(1, 1).getContext("2d", { willReadFrequently: true });
	const rgba = (color) => {
		canvas.clearRect(0, 0, 1, 1);
		canvas.fillStyle = color;
		canvas.fillRect(0, 0, 1, 1);
		const [r, g, b, a] = canvas.getImageData(0, 0, 1, 1).data;
		return [r, g, b, a / 255];
	};
	const over = ([r, g, b, a], below) => [r, g, b].map((value, i) => value * a + below[i] * (1 - a));
	const luminance = (color) => {
		const [r, g, b] = color.map((value) => {
			const part = value / 255;
			return part <= 0.04045 ? part / 12.92 : ((part + 0.055) / 1.055) ** 2.4;
		});
		return 0.2126 * r + 0.7152 * g + 0.0722 * b;
	};
	const background = (element) => {
		if (!element) return [255, 255, 255];
		return over(rgba(getComputedStyle(element).backgroundColor), background(element.parentElement));
	};
	const texts = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
	while (texts.nextNode()) {
		const element = texts.currentNode.parentElement;
		const box = element.getBoundingClientRect();
		if (!texts.currentNode.textContent.trim() || !visible(element) || box.width <= 1 || element.closest(":disabled")) continue;
		const below = background(element);
		let color = over(rgba(getComputedStyle(element).color), below);
		for (let e = element; e; e = e.parentElement) color = over([...color, Number(getComputedStyle(e).opacity)], below);
		const [light, dark] = [luminance(color), luminance(below)].sort((a, b) => b - a);
		const contrast = (light + 0.05) / (dark + 0.05);
		if (contrast < 4.5) wrong.push(`contrast ${contrast.toFixed(2)}: ${describe(element)}`);
	}
	return wrong;
}

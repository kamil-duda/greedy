const uploaded = document.getElementById("uploaded");
new tus.Upload(new Blob(["a,d\n", "1,y\n".repeat(262144)]), {
	endpoint: "/uploads",
	chunkSize: 256 * 1024,
	headers: { "X-CSRF-TOKEN": document.querySelector("meta[name=csrf-token]").content },
	metadata: { filename: "tus.csv" },
	onError: (error) => { uploaded.textContent = `failed: ${error}`; },
	onSuccess: () => { uploaded.textContent = "done"; },
}).start();

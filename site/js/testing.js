for (const button of document.querySelectorAll('.testing [data-copy]')) {
	const field = document.getElementById(button.dataset.copy);
	const status = button.nextElementSibling;
	button.hidden = false;
	field.addEventListener('input', () => { status.textContent = ''; });
	button.addEventListener('click', async () => {
		const text = field.value;
		if (!text.trim()) {
			status.textContent = 'Write your report first.';
			return;
		}
		try {
			await navigator.clipboard.writeText(text);
			status.textContent = 'Copied to clipboard.';
		} catch {
			field.focus();
			field.select();
			status.textContent = 'Text selected. Use Copy on your device.';
		}
	});
}

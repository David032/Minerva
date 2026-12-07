(() => {
    const boxes = () => Array.from(document.querySelectorAll("[data-interest-checkbox]"));
    const selectAll = document.getElementById("select-all-interests");
    const bulkButtons = Array.from(document.querySelectorAll("[data-bulk-action]"));

    function refresh() {
        const checked = boxes().filter((box) => box.checked).length;
        bulkButtons.forEach((button) => {
            button.disabled = checked === 0;
        });
        if (selectAll) {
            selectAll.checked = checked > 0 && checked === boxes().length;
        }
    }

    selectAll?.addEventListener("change", () => {
        boxes().forEach((box) => {
            box.checked = selectAll.checked;
        });
        refresh();
    });
    boxes().forEach((box) => box.addEventListener("change", refresh));

    document.addEventListener("click", (event) => {
        const button = event.target.closest("[data-confirm]");
        if (button && !window.confirm(button.dataset.confirm)) {
            event.preventDefault();
        }
    });
    refresh();
})();

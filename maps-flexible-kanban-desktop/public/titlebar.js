window.setMaximized = function (maximized) {
  const button = document.querySelector('[data-action="maximize"]');
  button.classList.toggle("zoomed", maximized);
  button.title = maximized ? "还原" : "最大化";
  button.setAttribute("aria-label", button.title);
};
document.querySelectorAll("[data-action]").forEach(function (button) {
  button.addEventListener("click", function () {
    location.href = "https://desktop.kanban.local/" + button.getAttribute("data-action");
  });
});
document.querySelector(".title").addEventListener("mousedown", function (event) {
  if (event.button !== 0) return;
  event.preventDefault();
  location.href = "https://desktop.kanban.local/" + (event.detail === 2 ? "maximize" : "drag");
});
document.addEventListener("keydown", function (event) {
  if (event.key === "Escape") {
    location.href = "https://desktop.kanban.local/exit-fullscreen";
  }
});

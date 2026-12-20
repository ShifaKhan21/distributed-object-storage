(function () {
  try {
    var saved = localStorage.getItem("vaultora-theme");
    var useDark = saved !== "light";
    document.documentElement.classList.toggle("dark", useDark);
  } catch (e) {
    document.documentElement.classList.add("dark");
  }
})();

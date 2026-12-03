/** The header button that opens the results window. */
export function statsButton(onClick: () => void): HTMLButtonElement {
  const button = document.createElement("button");
  button.type = "button";
  button.className = "stats-button";
  button.setAttribute("aria-label", "Statisztika");
  button.innerHTML = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M4 20h4V10H4v10zm6 0h4V4h-4v16zm6 0h4v-7h-4v7z"/></svg>`;
  button.addEventListener("click", onClick);
  return button;
}

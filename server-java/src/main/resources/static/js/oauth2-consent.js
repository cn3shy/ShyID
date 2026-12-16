document.addEventListener('DOMContentLoaded', () => {
  const form = document.querySelector('.consent-form');
  if (!form) return;

  form.addEventListener('submit', (event) => {
    if (form.dataset.submitting === 'true') {
      event.preventDefault();
      return;
    }
    form.dataset.submitting = 'true';
    const buttons = form.querySelectorAll('button');
    buttons.forEach((button) => {
      button.disabled = true;
      button.setAttribute('aria-disabled', 'true');
    });
    const allow = form.querySelector('.allow');
    if (allow) allow.textContent = '正在返回应用…';
  });
});

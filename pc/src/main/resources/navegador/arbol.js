// Árbol de la página para Claude: una línea por elemento, `rol "nombre" [ref_N]`.
// Recibe {inicio, filtro, profundidad, raiz}; devuelve {texto, siguiente}.
(args) => {
  let siguiente = args.inicio;
  const filtro = args.filtro;            // "interactive", "all" o null
  const maxProf = args.profundidad || 15;
  const vw = window.innerWidth, vh = window.innerHeight;
  const lineas = [];

  const visible = (el) => {
    const st = getComputedStyle(el);
    if (st.display === 'none' || st.visibility === 'hidden' || st.opacity === '0') return false;
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return false;
    if (filtro === 'all') return true;
    return r.bottom > 0 && r.right > 0 && r.top < vh && r.left < vw;
  };

  const rolDe = (el) => {
    const exp = el.getAttribute('role');
    if (exp) return exp;
    const t = el.tagName.toLowerCase();
    if (t === 'a' && el.hasAttribute('href')) return 'link';
    if (t === 'button') return 'button';
    if (t === 'select') return 'combobox';
    if (t === 'textarea') return 'textbox';
    if (t === 'input') {
      const ty = (el.getAttribute('type') || 'text').toLowerCase();
      if (ty === 'hidden') return null;
      if (['button', 'submit', 'reset', 'image'].includes(ty)) return 'button';
      if (ty === 'checkbox') return 'checkbox';
      if (ty === 'radio') return 'radio';
      if (ty === 'range') return 'slider';
      if (ty === 'search') return 'searchbox';
      return 'textbox';
    }
    if (/^h[1-6]$/.test(t)) return 'heading';
    if (t === 'img') return 'img';
    if (t === 'canvas') return 'canvas';
    if (t === 'video') return 'video';
    if (t === 'iframe') return 'iframe';
    if (el.isContentEditable && el.getAttribute('contenteditable') !== null) return 'textbox';
    if (el.hasAttribute('onclick') || (el.hasAttribute('tabindex') && el.tabIndex >= 0)) return 'generic-clickable';
    if (['p', 'li', 'td', 'th', 'label', 'span', 'div'].includes(t)) {
      const propio = Array.from(el.childNodes).filter(n => n.nodeType === 3).map(n => n.textContent).join(' ').trim();
      return propio ? 'text' : null;
    }
    return null;
  };

  const interactivo = (rol) => ['link', 'button', 'combobox', 'textbox', 'searchbox', 'checkbox', 'radio',
    'slider', 'generic-clickable', 'menuitem', 'tab', 'option', 'switch'].includes(rol);

  const corto = (s) => (s || '').replace(/\s+/g, ' ').trim().slice(0, 100);

  const nombreDe = (el, rol) => {
    const al = el.getAttribute('aria-label'); if (al) return corto(al);
    const lb = el.getAttribute('aria-labelledby');
    if (lb) { const o = document.getElementById(lb); if (o) return corto(o.innerText); }
    if (el.id) { const l = document.querySelector('label[for="' + CSS.escape(el.id) + '"]'); if (l) return corto(l.innerText); }
    if (rol === 'img') return corto(el.getAttribute('alt'));
    if (rol === 'text') return corto(Array.from(el.childNodes).filter(n => n.nodeType === 3).map(n => n.textContent).join(' '));
    if (el.tagName === 'INPUT' && ['button', 'submit', 'reset'].includes((el.type || '').toLowerCase())) return corto(el.value);
    if (el.placeholder) return corto(el.placeholder);
    if (el.title) return corto(el.title);
    return corto(el.innerText || el.textContent);
  };

  const extra = (el, rol) => {
    if (rol === 'textbox' || rol === 'searchbox') return el.value ? ' value="' + corto(el.value) + '"' : '';
    if (rol === 'checkbox' || rol === 'radio') return el.checked ? ' checked' : '';
    if (rol === 'combobox' && el.selectedOptions && el.selectedOptions[0]) return ' value="' + corto(el.selectedOptions[0].text) + '"';
    if (rol === 'link') return ' href="' + (el.getAttribute('href') || '').slice(0, 200) + '"';
    return '';
  };

  const recorrer = (el, prof, nivel) => {
    if (prof > maxProf || !(el instanceof Element)) return;
    let nivelHijos = nivel;
    if (visible(el)) {
      const rol = rolDe(el);
      if (rol && (filtro !== 'interactive' || interactivo(rol))) {
        let ref = el.getAttribute('data-fenix-ref');
        if (!ref) { ref = 'ref_' + (siguiente++); el.setAttribute('data-fenix-ref', ref); }
        lineas.push('  '.repeat(nivel) + rol + ' "' + nombreDe(el, rol).replace(/"/g, "'") + '"' + extra(el, rol) + ' [' + ref + ']');
        nivelHijos = nivel + 1;
      }
    } else if (getComputedStyle(el).display === 'none') {
      return;
    }
    for (const h of el.children) recorrer(h, prof + 1, nivelHijos);
  };

  const raiz = args.raiz ? document.querySelector('[data-fenix-ref="' + args.raiz + '"]') : document.body;
  if (!raiz) return { texto: null, siguiente };
  recorrer(raiz, 1, 0);
  return { texto: lineas.join('\n'), siguiente };
}

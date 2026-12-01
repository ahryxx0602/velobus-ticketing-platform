(function () {
  var STORAGE_KEY = 'velobus_theme_config_v3';
  var DEFAULT_THEME = {
    mode: 'light',
    primaryColor: '#D63F18',
    radius: '1rem',
    density: 'default'
  };
  var VALID_MODES = ['light', 'dark', 'system'];
  var VALID_RADII = ['0.375rem', '0.5rem', '0.75rem', '1rem'];
  var VALID_DENSITIES = ['compact', 'default', 'comfortable'];

  function normalizeHex(hex) {
    if (!hex || typeof hex !== 'string') return null;
    var clean = hex.replace('#', '').trim();
    if (/^[0-9a-fA-F]{3}$/.test(clean)) {
      return (
        '#' +
        clean[0].toUpperCase() + clean[0].toUpperCase() +
        clean[1].toUpperCase() + clean[1].toUpperCase() +
        clean[2].toUpperCase() + clean[2].toUpperCase()
      );
    }
    if (/^[0-9a-fA-F]{6}$/.test(clean)) {
      return '#' + clean.toUpperCase();
    }
    return null;
  }

  function hexToRgb(hex) {
    if (!hex || typeof hex !== 'string') return null;
    var clean = hex.replace('#', '').trim();
    if (clean.length === 3) {
      return [
        parseInt(clean[0] + clean[0], 16),
        parseInt(clean[1] + clean[1], 16),
        parseInt(clean[2] + clean[2], 16)
      ];
    }
    if (clean.length === 6) {
      return [
        parseInt(clean.substring(0, 2), 16),
        parseInt(clean.substring(2, 4), 16),
        parseInt(clean.substring(4, 6), 16)
      ];
    }
    return null;
  }

  function getLuminance(rgb) {
    var a = [rgb[0], rgb[1], rgb[2]].map(function (v) {
      var n = v / 255;
      return n <= 0.03928 ? n / 12.92 : Math.pow((n + 0.055) / 1.055, 2.4);
    });
    return a[0] * 0.2126 + a[1] * 0.7152 + a[2] * 0.0722;
  }

  function getRawContrast(hex1, hex2) {
    var rgb1 = hexToRgb(hex1);
    var rgb2 = hexToRgb(hex2);
    if (!rgb1 || !rgb2) return 1;
    var l1 = getLuminance(rgb1);
    var l2 = getLuminance(rgb2);
    var lighter = Math.max(l1, l2);
    var darker = Math.min(l1, l2);
    return (lighter + 0.05) / (darker + 0.05);
  }

  function getAccessibleTextColor(bgHex) {
    var norm = normalizeHex(bgHex) || bgHex;
    if (!hexToRgb(norm)) return '#141413';
    var whiteRatio = getRawContrast(norm, '#FFFFFF');
    if (whiteRatio >= 4.5) return '#FFFFFF';
    var charcoalRatio = getRawContrast(norm, '#141413');
    if (charcoalRatio >= 4.5) return '#141413';
    var blackRatio = getRawContrast(norm, '#000000');
    if (blackRatio >= 4.5) return '#000000';
    var highest = Math.max(whiteRatio, charcoalRatio, blackRatio);
    if (highest === blackRatio) return '#000000';
    if (highest === charcoalRatio) return '#141413';
    return '#FFFFFF';
  }

  try {
    var root = document.documentElement;
    if (!root) return;

    var cfg = {
      mode: DEFAULT_THEME.mode,
      primaryColor: DEFAULT_THEME.primaryColor,
      radius: DEFAULT_THEME.radius,
      density: DEFAULT_THEME.density
    };

    try {
      var raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        var parsed = JSON.parse(raw);
        if (parsed && typeof parsed === 'object') {
          if (VALID_MODES.indexOf(parsed.mode) !== -1) cfg.mode = parsed.mode;
          if (VALID_RADII.indexOf(parsed.radius) !== -1) cfg.radius = parsed.radius;
          if (VALID_DENSITIES.indexOf(parsed.density) !== -1) cfg.density = parsed.density;
          var normPrimary = typeof parsed.primaryColor === 'string' ? normalizeHex(parsed.primaryColor) : null;
          if (normPrimary) cfg.primaryColor = normPrimary;
        }
      }
    } catch (_) {}

    // 1. Mode (dark class)
    var prefersDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
    var isDark = cfg.mode === 'dark' || (cfg.mode === 'system' && prefersDark);
    if (isDark) {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }

    // 2. Radius & Role-Specific Geometry
    var numRadius = parseFloat(cfg.radius) || 16;
    var px = cfg.radius.indexOf('rem') !== -1 ? numRadius * 16 : numRadius;
    root.style.setProperty('--radius', cfg.radius);
    root.style.setProperty('--radius-surface', px + 'px');
    root.style.setProperty('--radius-control', Math.round(px * 0.625) + 'px');
    root.style.setProperty('--radius-checkbox', '5px');
    root.style.setProperty('--radius-calendar', '8px');
    root.style.setProperty('--radius-badge', '999px');

    // 3. Density
    root.setAttribute('data-density', cfg.density);

    // 4. Primary color override & accessible foreground tokens
    if (cfg.primaryColor && cfg.primaryColor !== DEFAULT_THEME.primaryColor) {
      var accessibleText = getAccessibleTextColor(cfg.primaryColor);
      root.style.setProperty('--primary', cfg.primaryColor);
      root.style.setProperty('--ring', cfg.primaryColor);
      root.style.setProperty('--primary-foreground', accessibleText);
      root.style.setProperty('--primary-effective', cfg.primaryColor);
      root.style.setProperty('--primary-effective-foreground', accessibleText);
    } else {
      root.style.removeProperty('--primary');
      root.style.removeProperty('--ring');
      root.style.removeProperty('--primary-foreground');
      root.style.removeProperty('--primary-effective');
      root.style.removeProperty('--primary-effective-foreground');
    }
  } catch (_) {}
})();

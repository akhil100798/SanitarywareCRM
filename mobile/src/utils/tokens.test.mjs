import assert from 'node:assert/strict';
import test from 'node:test';
import {
  darkPalette,
  getThemeColors,
  lightPalette,
  palettes,
  radii,
  spacing,
  typography
} from '../theme/tokens.js';

const REQUIRED_COLOR_KEYS = [
  'mode',
  'primary',
  'primaryAccent',
  'primaryDark',
  'primarySubtle',
  'background',
  'canvas',
  'surface',
  'card',
  'text',
  'textSecondary',
  'muted',
  'border',
  'danger',
  'warning',
  'success',
  'info',
  'tabBarBg',
  'tabBarBorder'
];

test('Swiss Ceramic light and dark palettes define all required semantic tokens', () => {
  for (const key of REQUIRED_COLOR_KEYS) {
    assert.ok(lightPalette[key], `Missing lightPalette.${key}`);
    assert.ok(darkPalette[key], `Missing darkPalette.${key}`);
  }

  assert.equal(lightPalette.canvas, '#F8FAFC');
  assert.equal(lightPalette.surface, '#FFFFFF');
  assert.equal(lightPalette.primary, '#0F766E');

  assert.equal(darkPalette.canvas, '#0B1120');
  assert.equal(darkPalette.surface, '#131C31');
  assert.equal(darkPalette.primary, '#14B8A6');

  assert.equal(getThemeColors('light'), palettes.light);
  assert.equal(getThemeColors('dark'), palettes.dark);
  assert.equal(getThemeColors('unknown'), palettes.light);
});

test('spacing, radii, and tabular typography tokens are complete', () => {
  assert.ok(spacing.md > spacing.sm);
  assert.ok(radii.lg > radii.md);
  assert.deepEqual(typography.tabularNumber.fontVariant, ['tabular-nums']);
  assert.deepEqual(typography.mono.fontVariant, ['tabular-nums']);
  assert.ok(typography.kpiNumber.fontSize >= 20);
});

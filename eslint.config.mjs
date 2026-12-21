// Shared ESLint flat configuration for Phase 1 JS/TS workspaces.
// Individual workspaces can extend rules once dependencies are installed.
import tseslint from 'typescript-eslint';

export const baseRules = {
  'no-console': ['warn', { allow: ['warn', 'error'] }],
  'no-var': 'error',
  'prefer-const': 'error',
  eqeqeq: ['error', 'always'],
};

export default [
  {
    ignores: [
      '**/node_modules/**',
      '**/dist/**',
      '**/.next/**',
      'packages/generated-clients/**',
      'apps/windows/**',
      'apps/android/**',
    ],
  },
  {
    files: ['**/*.{ts,tsx,mts,cts}'],
    languageOptions: {
      parser: tseslint.parser,
    },
    rules: baseRules,
  },
  {
    files: ['**/*.{js,mjs,cjs}'],
    rules: baseRules,
  },
];

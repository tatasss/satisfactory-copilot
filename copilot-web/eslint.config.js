// @ts-check
const eslint = require('@eslint/js');
const { defineConfig } = require('eslint/config');
const tseslint = require('typescript-eslint');
const angular = require('angular-eslint');

module.exports = defineConfig([
  // Client généré (D-29) : jamais édité, donc jamais linté.
  { ignores: ['src/app/api/generated/**'] },
  {
    files: ['**/*.ts'],
    extends: [
      eslint.configs.recommended,
      tseslint.configs.recommended,
      tseslint.configs.stylistic,
      angular.configs.tsRecommended,
    ],
    processor: angular.processInlineTemplates,
    rules: {
      '@angular-eslint/directive-selector': [
        'error',
        {
          type: 'attribute',
          prefix: 'app',
          style: 'camelCase',
        },
      ],
      '@angular-eslint/component-selector': [
        'error',
        {
          type: 'element',
          prefix: 'app',
          style: 'kebab-case',
        },
      ],
    },
  },
  {
    // D-31, D-85 : planner/ est chargé en lazy, il doit rester hors du bundle initial.
    files: ['src/app/shell/**/*.ts', 'src/app/shared/**/*.ts'],
    rules: {
      '@typescript-eslint/no-restricted-imports': [
        'error',
        {
          patterns: [
            {
              group: ['**/planner', '**/planner/**'],
              message: "shell/ et shared/ n'importent jamais planner/, chargé en lazy (D-31, D-85).",
            },
            {
              group: ['**/factory', '**/factory/**'],
              message: "shell/ et shared/ n'importent jamais factory/, chargé en lazy (D-120).",
            },
          ],
        },
      ],
    },
  },
  {
    // marked (shared/markdown) ne doit pas entrer dans le bundle initial : seul factory/ (lazy) l'utilise.
    files: ['src/app/shell/**/*.ts'],
    rules: {
      '@typescript-eslint/no-restricted-imports': [
        'error',
        {
          patterns: [
            { group: ['**/planner', '**/planner/**'], message: "shell/ n'importe jamais planner/, chargé en lazy (D-31, D-85)." },
            { group: ['**/factory', '**/factory/**'], message: "shell/ n'importe jamais factory/, chargé en lazy (D-120)." },
            { group: ['**/shared/markdown', '**/shared/markdown/**'], message: "shell/ n'importe jamais shared/markdown : marked reste hors du bundle initial." },
          ],
        },
      ],
    },
  },
  {
    files: ['**/*.html'],
    extends: [angular.configs.templateRecommended, angular.configs.templateAccessibility],
    rules: {},
  },
]);

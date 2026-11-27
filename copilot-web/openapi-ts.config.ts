import { defineConfig } from '@hey-api/openapi-ts';

// Client HTTP généré depuis le contrat de copilot-app (D-28, D-29). Ne jamais éditer src/app/api/generated/ :
// le régénérer avec `npm run gen:api`.
export default defineConfig({
  input: '../copilot-app/openapi.json',
  output: 'src/app/api/generated',
  plugins: [
    '@hey-api/client-angular',
    { name: '@angular/common', httpRequests: true, httpResources: true },
  ],
});

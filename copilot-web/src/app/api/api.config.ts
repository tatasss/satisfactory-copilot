import { EnvironmentProviders, makeEnvironmentProviders } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';

import { client } from './generated/client.gen';
import { provideHeyApiClient } from './generated/client/client.gen';

/**
 * Branche le client généré (D-29) sur le `HttpClient` d'Angular. L'URL de base est relative : en dev, le proxy
 * de `ng serve` (`proxy.conf.json`) envoie `/api` vers le back-end sur `http://localhost:8080`.
 */
export function provideApi(): EnvironmentProviders {
  client.setConfig({ baseUrl: '' });
  return makeEnvironmentProviders([provideHttpClient(), provideHeyApiClient(client)]);
}

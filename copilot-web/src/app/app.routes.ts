import { Routes } from '@angular/router';

/**
 * Deux écrans, chacun chargé en lazy (D-31). Aucune route ne finit par un segment qui contient un point : nginx la
 * prendrait pour un fichier et répondrait 404 (D-57).
 */
export const routes: Routes = [
  {
    path: '',
    title: 'Satisfactory Copilot',
    loadComponent: () => import('./planner/planner-page/planner-page').then(module => module.PlannerPage),
  },
  {
    path: 'usine',
    title: 'Mon usine · Satisfactory Copilot',
    loadComponent: () => import('./factory/factory-page/factory-page').then(module => module.FactoryPage),
  },
  { path: '**', redirectTo: '' },
];

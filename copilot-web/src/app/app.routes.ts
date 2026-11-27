import { Routes } from '@angular/router';

/** Un seul écran en v1, chargé en lazy pour qu'un second écran ne change pas la structure (D-31). */
export const routes: Routes = [
  {
    path: '',
    title: 'Satisfactory Copilot',
    loadComponent: () => import('./planner/planner-page/planner-page').then(module => module.PlannerPage),
  },
  { path: '**', redirectTo: '' },
];

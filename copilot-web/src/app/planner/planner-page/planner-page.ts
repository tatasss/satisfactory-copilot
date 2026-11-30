import {
  Component,
  DOCUMENT,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  untracked,
  viewChild,
} from '@angular/core';
import { MatProgressBar } from '@angular/material/progress-bar';

import { CatalogState } from '../../shared/catalog/catalog-state';
import { ProblemBanner } from '../../shared/problem-banner/problem-banner';
import { planTitle } from '../../shared/format/format';
import { ObjectivePanel } from '../objective/objective-panel/objective-panel';
import { type PlannerDraft, PlannerState } from '../planner-state';
import { ByproductAlerts } from '../results/byproduct-alerts/byproduct-alerts';
import { PlanProblem } from '../results/plan-problem/plan-problem';
import { PlanView } from '../results/plan-view/plan-view';
import { SummaryCards } from '../results/summary-cards/summary-cards';
import { type PendingPlan, savePendingPlan, takePendingPlan } from './pending-plan';
import { ViewFailedMark } from './view-failed';

/**
 * Écran principal (maquette v1) : panneau Objectif à gauche, résultats à droite ; sur petit écran, le panneau
 * Objectif passe au-dessus des résultats.
 */
@Component({
  selector: 'app-planner-page',
  imports: [
    ByproductAlerts,
    MatProgressBar,
    ObjectivePanel,
    PlanProblem,
    PlanView,
    ProblemBanner,
    SummaryCards,
    ViewFailedMark,
  ],
  templateUrl: './planner-page.html',
  styleUrl: './planner-page.scss',
})
export class PlannerPage {
  protected readonly state = inject(PlannerState);
  private readonly catalog = inject(CatalogState);
  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);
  /** Le panneau Objectif ; absent tant que la vue n'est pas créée (le catalogue peut déjà être chargé au démarrage). */
  private readonly objective = viewChild(ObjectivePanel);
  private readonly injector = inject(Injector);
  private readonly document = inject(DOCUMENT);

  /** Formulaire et mode laissés par « Réessayer » avant le rechargement (D-103) ; lus, et effacés, une seule fois. */
  private pending: PendingPlan | undefined;
  /**
   * Brouillon laissé en mémoire par la page précédente (retour d'un autre écran) : remis sans recalcul, le plan étant
   * encore dans `PlannerState`. « Réessayer » reste prioritaire : après un rechargement il n'y en a pas, et s'il y en a
   * un, l'instantané de `sessionStorage` est plus récent.
   */
  private draft: PlannerDraft | undefined;

  constructor() {
    const taken = takePendingPlan(this.document.defaultView);
    // Un instantané illisible est signalé tout de suite, sans attendre le catalogue (D-108).
    if (taken === 'invalid') {
      this.state.restoreFailed.set(true);
    } else {
      this.pending = taken;
    }
    this.draft = this.pending ? undefined : this.state.draft;
    // Le formulaire se remplit une fois tout le catalogue lu : ses plafonds, alternatives et recherches en dépendent.
    // Une lecture en erreur ferait prendre « pas chargé » pour « plus au catalogue » et perdre ces choix : l'instantané
    // attend alors que « Réessayer » du catalogue aboutisse (revue Opus).
    effect(() => {
      const panel = this.objective();
      if ((!this.pending && !this.draft) || !panel || this.catalog.catalogLoading() || this.catalog.catalogFailed()) {
        return;
      }
      const { pending, draft } = this;
      this.pending = undefined;
      this.draft = undefined;
      untracked(() => {
        if (pending) {
          if (panel.restore(pending.form, pending.mode) === 'invalid') {
            this.state.restoreFailed.set(true);
          }
        } else if (draft) {
          panel.restoreDraft(draft.form, draft.mode, draft.importedFrom);
        }
      });
    });
    // Quitter l'écran détruit la page, pas `PlannerState` : le formulaire y est laissé pour le retour. Un brouillon pas
    // encore remis (catalogue en chargement) reste tel quel : le panneau est alors encore vide.
    inject(DestroyRef).onDestroy(() => {
      const panel = this.objective();
      if (panel && !this.pending && !this.draft) {
        this.state.draft = { mode: this.state.mode(), ...panel.draft() };
      }
    });
  }

  /**
   * Le chunk de la vue du plan n'a pas pu se charger (D-92), le plus souvent un réseau coupé ou un client périmé après
   * un déploiement (noms hachés disparus) : seule une page rechargée retrouve des chunks cohérents. Le formulaire et le
   * mode passent par `sessionStorage` (D-103) : le plan est recalculé au démarrage suivant.
   */
  protected reloadPage(): void {
    const panel = this.objective();
    if (panel) {
      savePendingPlan(this.document.defaultView, { mode: this.state.mode(), form: panel.snapshot() });
    }
    this.reloadWindow();
  }

  private reloadWindow(): void {
    this.document.defaultView?.location.reload();
  }

  /**
   * « Passer en débit fixe » (D-79) : recalcule depuis le formulaire comme la bascule de mode (D-81). Si le calcul
   * part, le bandeau qui porte le bouton disparaît avec la réponse et le focus passe au bouton « Débit fixe » de la
   * bascule, pour ne pas retomber sur la page (WCAG 2.4.3). Sinon, le bandeau reste et le focus va au premier champ en
   * erreur, le plus souvent le débit qui n'avait jamais été saisi. Le champ du débit n'existe qu'après le rendu.
   */
  protected switchToFixed(): void {
    const calculating = this.objective()?.changeMode('FIXED') ?? false;
    afterNextRender(
      () => {
        if (calculating || !this.objective()?.focusFirstInvalid()) {
          this.host.nativeElement
            .querySelector<HTMLElement>('.mode-toggle mat-button-toggle[value="FIXED"] button')
            ?.focus();
        }
      },
      { injector: this.injector },
    );
  }

  /**
   * Titre du plan, construit sur la requête soumise qui l'a produit (D-35), jamais sur le formulaire en cours ; pendant
   * un calcul, il reste celui du plan précédent encore affiché. Un plan maximisé est titré avec le débit obtenu, pas
   * avec la proportion saisie.
   */
  protected readonly title = computed(() => {
    const target = this.state.displayedRequest()?.targets[0];
    const plan = this.state.displayedPlan();
    const node = plan?.targets.find(candidate => candidate.item.id === target?.itemId);
    const item =
      node?.item ??
      (this.catalog.items.hasValue() ? this.catalog.items.value().find(candidate => candidate.id === target?.itemId) : undefined);
    const rate = plan?.mode === 'MAXIMISE' && node ? node.ratePerMinute : target?.ratePerMinute;
    return target && item && rate !== undefined ? planTitle(item, rate) : '';
  });
}

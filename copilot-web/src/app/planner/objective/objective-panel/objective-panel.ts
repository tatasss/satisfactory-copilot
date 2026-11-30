import { Component, ElementRef, computed, inject, linkedSignal, signal, viewChild } from '@angular/core';
import { FormField, applyEach, disabled, form, submit, validate } from '@angular/forms/signals';
import { MatAutocomplete, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButton } from '@angular/material/button';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatOption } from '@angular/material/core';
import { MatError, MatFormField, MatLabel, MatSuffix } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';

import type { FactoryReportDto, PlanRequestDto, RecipeRefDto, ResourceDto } from '../../../api/generated';
import { filterByName, searchKey } from '../../../shared/format/search';
import { formatNumber, itemLabels, rateUnit } from '../../../shared/format/format';
import { CatalogState } from '../../../shared/catalog/catalog-state';
import { ProblemBanner } from '../../../shared/problem-banner/problem-banner';
import { SaveState } from '../../../shared/savegame/save-state';
import { ALTERNATES_FIELD_PREFIX, ITEM_FIELD, RATE_FIELD, isLimitRateField, limitRateField } from '../../field-paths';
import { type PlanMode, PlannerState } from '../../planner-state';
import { AlternateRecipes } from '../alternate-recipes/alternate-recipes';
import { type LimitRow, ResourceLimits } from '../resource-limits/resource-limits';
import { type ImportedProgress, MamResearch } from '../mam-research/mam-research';

/** Bornes du débit d'un objectif, alignées sur le serveur (D-17). */
const MIN_RATE = 1e-6;
const MAX_RATE = 1e9;
/**
 * Proportion envoyée en Maximiser (D-80) : avec un seul objectif, le plan ne dépend pas de la proportion, et λ vaut
 * alors le débit maximal obtenu.
 */
const MAXIMISE_PROPORTION = 1;
/** Borne haute d'un plafond saisi, alignée sur le serveur (D-75). */
const MAX_LIMIT = 1e6;

export interface Objective {
  /**
   * Id de l'item choisi dans l'autocomplétion, ou le texte tapé tant qu'aucun choix n'a été fait (D-105) : le texte
   * désigne l'item qui porte ce nom, s'il est seul à le porter.
   */
  item: string;
  /** Débit voulu en Débit fixe ; NaN tant que le champ est vide. Masqué et gardé en Maximiser (D-80). */
  rate: number;
  alternatesEnabled: boolean;
  alternateIds: string[];
  /** Une ligne par ressource, dans l'ordre reçu. */
  limits: LimitRow[];
  /** Recherches du MAM cochées, dans l'ordre où elles l'ont été (D-99). */
  mamResearchIds: string[];
  /**
   * Schematics achetés importés d'une sauvegarde (D-122) ; `null` : progression saisie à la main, avec les recherches du
   * MAM. Présents, ils remplacent les recherches du MAM dans la requête.
   */
  schematicIds: string[] | null;
}

const emptyLimits = (resources: ResourceDto[]): LimitRow[] =>
  resources.map(resource => ({ itemId: resource.item.id, rate: NaN }));

const empty = (resources: ResourceDto[]): Objective => ({
  item: '',
  rate: NaN,
  alternatesEnabled: false,
  alternateIds: [],
  limits: emptyLimits(resources),
  mamResearchIds: [],
  schematicIds: null,
});

const isObject = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null;
const isStrings = (value: unknown): value is string[] => Array.isArray(value) && value.every(id => typeof id === 'string');
/** JSON écrit un NaN (champ vide) comme `null` : tout ce qui n'est pas un nombre vaut un champ vide. */
const asRate = (value: unknown): number => (typeof value === 'number' ? value : NaN);

/** Un instantané d'avant l'import (D-122) n'a pas le champ : il vaut la saisie à la main. */
const readSchematicIds = (value: unknown): string[] | null | undefined =>
  value === undefined || value === null ? null : isStrings(value) ? value : undefined;

/**
 * Relit un instantané du formulaire (D-103), venu d'un stockage que rien ne garantit : `undefined` si sa forme n'est pas
 * la bonne. Les plafonds, alternatives et recherches que le catalogue ne connaît plus sont laissés de côté ; un item
 * disparu reste dans le champ, et sa validation le signale.
 */
function readObjective(
  saved: unknown,
  resources: ResourceDto[],
  knownAlternateIds: Set<string>,
  knownResearchIds: Set<string>,
): Objective | undefined {
  const schematicIds = isObject(saved) ? readSchematicIds(saved['schematicIds']) : undefined;
  if (
    !isObject(saved) ||
    schematicIds === undefined ||
    typeof saved['item'] !== 'string' ||
    typeof saved['alternatesEnabled'] !== 'boolean' ||
    !isStrings(saved['alternateIds']) ||
    !isStrings(saved['mamResearchIds']) ||
    !Array.isArray(saved['limits'])
  ) {
    return undefined;
  }
  const typed = new Map<string, number>();
  for (const row of saved['limits']) {
    if (isObject(row) && typeof row['itemId'] === 'string') {
      typed.set(row['itemId'], asRate(row['rate']));
    }
  }
  return {
    item: saved['item'],
    rate: asRate(saved['rate']),
    alternatesEnabled: saved['alternatesEnabled'],
    alternateIds: saved['alternateIds'].filter(id => knownAlternateIds.has(id)),
    limits: resources.map(resource => ({ itemId: resource.item.id, rate: typed.get(resource.item.id) ?? NaN })),
    mamResearchIds: saved['mamResearchIds'].filter(id => knownResearchIds.has(id)),
    schematicIds,
  };
}

/** Issue de {@link ObjectivePanel.restore} : formulaire rempli, saisie de l'utilisateur gardée, ou instantané illisible. */
export type RestoreOutcome = 'restored' | 'kept' | 'invalid';

/** 0,000001 : formatNumber arrondirait la borne basse à 0. */
const MIN_RATE_TEXT = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 6 }).format(MIN_RATE);

/**
 * Panneau Objectif (D-32, D-34, D-76, D-77, D-80, D-99) : mode, item, débit (masqué en Maximiser), plafonds des
 * ressources, recherches du MAM, recettes alternatives, Réinitialiser et Calculer.
 */
@Component({
  selector: 'app-objective-panel',
  imports: [
    AlternateRecipes,
    FormField,
    MatAutocomplete,
    MatAutocompleteTrigger,
    MatButton,
    MatButtonToggle,
    MatButtonToggleGroup,
    MatError,
    MatFormField,
    MatIcon,
    MatInput,
    MatLabel,
    MatOption,
    MamResearch,
    MatSuffix,
    ProblemBanner,
    ResourceLimits,
  ],
  templateUrl: './objective-panel.html',
  styleUrl: './objective-panel.scss',
})
export class ObjectivePanel {
  protected readonly state = inject(PlannerState);
  protected readonly catalog = inject(CatalogState);
  private readonly saveState = inject(SaveState);
  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);
  /** La section des recherches du MAM ; absente tant que le catalogue n'en a pas. */
  private readonly mam = viewChild(MamResearch);

  private readonly items = computed(() => (this.catalog.items.hasValue() ? this.catalog.items.value() : []));
  protected readonly alternates = computed(() =>
    this.catalog.alternateRecipes.hasValue() ? this.catalog.alternateRecipes.value() : [],
  );
  protected readonly resources = computed(() => (this.catalog.resources.hasValue() ? this.catalog.resources.value() : []));
  protected readonly mamTrees = computed(() =>
    this.catalog.mamResearch.hasValue() ? this.catalog.mamResearch.value() : [],
  );

  /**
   * Alternatives qu'une recherche du MAM cochée accorde, une fois chacune, dans l'ordre de la liste des recherches : le
   * plan les utilise sans qu'elles soient cochées (D-100).
   */
  protected readonly grantedAlternates = computed(() => {
    const checked = new Set(this.objective.mamResearchIds().value());
    const granted = new Map<string, RecipeRefDto>();
    for (const tree of this.mamTrees()) {
      for (const research of tree.researches) {
        if (checked.has(research.id)) {
          research.recipes.filter(recipe => recipe.alternate).forEach(recipe => granted.set(recipe.id, recipe));
        }
      }
    }
    return [...granted.values()];
  });

  /** Section « Recherches du MAM » dépliée ; repliée au départ et à la réinitialisation. */
  protected readonly mamResearchOpen = signal(false);

  /** Fichier et relevé de la progression importée (D-122), pour son résumé : ils ne font pas partie du formulaire. */
  private readonly importedFrom = signal<ImportedProgress | undefined>(undefined);

  /** Progression importée qui remplace les cases du MAM ; `undefined` en saisie à la main. */
  protected readonly imported = computed<ImportedProgress | undefined>(() =>
    this.model().schematicIds === null ? undefined : (this.importedFrom() ?? {}),
  );

  protected readonly maximise = computed(() => this.state.mode() === 'MAXIMISE');
  /**
   * L'utilisateur a choisi un mode depuis l'ouverture ou la dernière réinitialisation : comme une saisie, il l'emporte
   * sur l'instantané que {@link restore} remettrait (D-108). Le mode ne rend pas le formulaire `dirty`.
   */
  private modeChosen = false;

  /** Le formulaire ; ses lignes de plafonds suivent les ressources reçues et gardent les valeurs déjà saisies. */
  protected readonly model = linkedSignal<ResourceDto[], Objective>({
    source: this.resources,
    computation: (resources, previous) => {
      const current = previous?.value ?? empty([]);
      const typed = new Map(current.limits.map(row => [row.itemId, row.rate]));
      return {
        ...current,
        limits: resources.map(resource => ({ itemId: resource.item.id, rate: typed.get(resource.item.id) ?? NaN })),
      };
    },
  });

  /** Item d'id donné, tel que l'autocomplétion le met dans le champ après un choix dans la liste (D-105). */
  private readonly itemById = computed(() => new Map(this.items().map(item => [item.id, item])));

  /** Libellé de chaque item : son nom, avec sa forme si un autre item porte le même nom (D-110). */
  private readonly labels = computed(() => itemLabels(this.items()));

  /**
   * Les items et leur libellé, pour filtrer les options sur ce que le joueur lit, avec les clés de recherche du nom et du
   * libellé, calculées une fois par catalogue plutôt qu'à chaque frappe.
   */
  private readonly labelledItems = computed(() => {
    const labels = this.labels();
    return this.items().map(item => {
      const name = labels.get(item.id) ?? item.name;
      return { item, name, keys: [searchKey(item.name), searchKey(name)] };
    });
  });

  /**
   * Items que désigne le champ (D-105) : celui dont l'id est dans le champ, sinon ceux dont le nom ou le libellé (D-110),
   * sans accents ni casse, est le texte saisi. Plusieurs, si le texte est un nom que portent plusieurs items.
   */
  private readonly candidates = computed(() => {
    const value = this.model().item;
    const chosen = this.itemById().get(value);
    if (chosen) {
      return [chosen];
    }
    const key = searchKey(value);
    return key
      ? this.labelledItems()
          .filter(({ keys }) => keys.includes(key))
          .map(({ item }) => item)
      : [];
  });

  /** L'item du champ ; aucun si le texte ne désigne rien, ou plusieurs items (voir `candidates`). */
  protected readonly selectedItem = computed(() => {
    const [only, ...others] = this.candidates();
    return others.length === 0 ? only : undefined;
  });

  protected readonly unit = computed(() => rateUnit(this.selectedItem()?.form ?? 'SOLID'));

  /** Nom que le champ affiche pour la valeur de l'option choisie (son id) ; un texte tapé reste tel quel. */
  protected readonly itemLabel = (value: string | null): string => (value ? (this.labels().get(value) ?? value) : '');

  /** Les options suivent le texte que le champ affiche, donc le libellé de l'item une fois qu'il est choisi. */
  protected readonly itemOptions = computed(() =>
    filterByName(this.labelledItems(), this.itemLabel(this.model().item)).slice(0, 50),
  );

  protected readonly relevantItemIds = computed(() => {
    const ids = new Set(this.state.planItemIds());
    const item = this.selectedItem();
    if (item) {
      ids.add(item.id);
    }
    return ids;
  });

  protected readonly alternatesServerError = computed(
    () => Object.entries(this.state.fieldErrors()).find(([field]) => field.startsWith(ALTERNATES_FIELD_PREFIX))?.[1],
  );

  /**
   * Section « Mes ressources » dépliée : repliée au départ, dépliée d'office à chaque réponse où le serveur refuse un
   * plafond, pour que son erreur soit visible ; l'utilisateur la replie ou la déplie librement ensuite. La source est
   * l'objet des erreurs lui-même, nouveau à chaque réponse : deux refus de suite rouvrent tous deux la section.
   */
  protected readonly resourcesOpen = linkedSignal<Record<string, string>, boolean>({
    source: this.state.fieldErrors,
    computation: (errors, previous) =>
      Object.keys(errors).some(isLimitRateField) || (previous?.value ?? false),
  });

  protected readonly objective = form(this.model, path => {
    validate(path.item, ({ value }) => {
      if (!value().trim()) {
        return { kind: 'required', message: 'Choisis un item à produire.' };
      }
      const item = this.selectedItem();
      if (!item) {
        if (this.candidates().length > 1) {
          return { kind: 'ambiguous-item', message: 'Plusieurs items portent ce nom : choisis-le dans la liste.' };
        }
        return { kind: 'unknown-item', message: 'Choisis un item de la liste.' };
      }
      return this.serverError(ITEM_FIELD, submitted => submitted?.targets[0]?.itemId === item.id);
    });
    validate(path.rate, ({ value }) => {
      if (this.maximise()) {
        return undefined;
      }
      const rate = value();
      if (!Number.isFinite(rate)) {
        return { kind: 'required', message: 'Indique un débit.' };
      }
      if (rate < MIN_RATE) {
        return { kind: 'min', message: `Le débit doit être d’au moins ${MIN_RATE_TEXT} ${this.unit()}.` };
      }
      if (rate > MAX_RATE) {
        return { kind: 'max', message: `Le débit doit être d’au plus ${formatNumber(MAX_RATE)} ${this.unit()}.` };
      }
      return this.serverError(RATE_FIELD, submitted => submitted?.targets[0]?.ratePerMinute === rate);
    });
    disabled(path.alternateIds, ({ valueOf }) => !valueOf(path.alternatesEnabled));
    applyEach(path.limits, row => {
      validate(row.rate, ({ value, valueOf }) => {
        const rate = value();
        if (!Number.isFinite(rate)) {
          return undefined;
        }
        const itemId = valueOf(row.itemId);
        if (rate < 0 || rate > MAX_LIMIT) {
          const itemForm = this.resources().find(resource => resource.item.id === itemId)?.item.form ?? 'SOLID';
          return {
            kind: 'range',
            message: `Le plafond doit être compris entre 0 et ${formatNumber(MAX_LIMIT)} ${rateUnit(itemForm)}.`,
          };
        }
        return this.limitServerError(itemId, rate);
      });
    });
  });

  protected onSubmit(event: Event): void {
    event.preventDefault();
    this.submitForm();
  }

  /**
   * Change de mode (D-81) ; si un plan a déjà été demandé, recalcule depuis le formulaire, avec ce qui y a été modifié
   * depuis. Un formulaire invalide montre ses erreurs, et le mode change sans calcul. Renvoie `true` si un calcul part.
   */
  changeMode(mode: PlanMode): boolean {
    this.modeChosen = true;
    this.state.mode.set(mode);
    if (!this.state.submitted()) {
      return false;
    }
    this.submitForm();
    return this.objective().valid();
  }

  /** Donne le focus au premier champ en erreur affiché ; `false` s'il n'y en a aucun. */
  focusFirstInvalid(): boolean {
    const field = this.host.nativeElement.querySelector<HTMLElement>('.mat-form-field-invalid input');
    field?.focus();
    return !!field;
  }

  /**
   * Le formulaire tel qu'il est (D-103), pour que la page le mette à l'abri d'un rechargement. Les champs vides y sont
   * des NaN, que JSON écrit `null` : {@link restore} les relit comme vides.
   */
  snapshot(): Objective {
    return this.model();
  }

  /** Le brouillon de la page (formulaire et origine de la progression importée), que {@link restoreDraft} remet. */
  draft(): { form: Objective; importedFrom: ImportedProgress | undefined } {
    return { form: this.model(), importedFrom: this.importedFrom() };
  }

  /**
   * Remplit le formulaire avec un instantané relu d'un stockage (D-103), passe au mode donné et recalcule le plan comme
   * un clic sur Calculer. À appeler une fois le catalogue chargé. Sans rien changer, renvoie `'kept'` si l'utilisateur a
   * déjà modifié le formulaire ou choisi un mode pendant le chargement (sa saisie l'emporte, D-108), et `'invalid'` si
   * l'instantané n'a pas la bonne forme.
   */
  restore(saved: unknown, mode: PlanMode): RestoreOutcome {
    const outcome = this.fill(saved, mode);
    if (outcome === 'restored') {
      this.submitForm();
    }
    return outcome;
  }

  /**
   * Remet le brouillon qu'une page détruite a laissé en mémoire : comme {@link restore}, mais sans calcul, le plan étant
   * encore dans `PlannerState`. `importedFrom` redonne son résumé complet à la progression importée.
   */
  restoreDraft(saved: unknown, mode: PlanMode, importedFrom: ImportedProgress | undefined): RestoreOutcome {
    return this.fill(saved, mode, importedFrom);
  }

  private fill(saved: unknown, mode: PlanMode, importedFrom?: ImportedProgress): RestoreOutcome {
    if (this.objective().dirty() || this.modeChosen) {
      return 'kept';
    }
    const objective = readObjective(
      saved,
      this.resources(),
      new Set(this.alternates().map(alternate => alternate.id)),
      new Set(this.mamTrees().flatMap(tree => tree.researches.map(research => research.id))),
    );
    if (!objective) {
      return 'invalid';
    }
    this.state.mode.set(mode);
    this.model.set(objective);
    this.importedFrom.set(importedFrom ?? this.importedFromSave(objective.schematicIds));
    return 'restored';
  }

  /**
   * Le fichier et le relevé de la sauvegarde lue dans `SaveState`, si c'est de lui que viennent ces schematics : sans
   * cela, un formulaire repris après un rechargement n'a pas de quoi refaire le résumé de l'import.
   */
  private importedFromSave(schematicIds: string[] | null): ImportedProgress | undefined {
    const progress = this.saveState.report()?.progress;
    const same =
      schematicIds !== null &&
      progress !== undefined &&
      progress.schematicIds.length === schematicIds.length &&
      progress.schematicIds.every((id, index) => id === schematicIds[index]);
    return same ? { fileName: this.saveState.fileName(), progress } : undefined;
  }

  private submitForm(): void {
    // Une erreur de champ du serveur ne doit pas empêcher de renvoyer la même valeur (D-106) ; elle revient avec la
    // réponse si le serveur la refuse encore.
    this.state.dismissFieldErrors();
    submit(this.objective, {
      // Une autre erreur bloque l'envoi : rien ne part, l'erreur du serveur reste affichée à côté (D-108). Les plafonds
      // en erreur, du client ou du serveur, déplient leur section.
      onInvalid: () => {
        this.state.restoreFieldErrors();
        if (this.objective.limits().invalid()) {
          this.resourcesOpen.set(true);
        }
      },
      action: async () => this.send(),
    });
  }

  /** Construit la requête depuis le formulaire, valide, et lance le calcul. */
  private send(): void {
    const item = this.selectedItem();
    if (!item) {
      return;
    }
    const { rate, alternatesEnabled, alternateIds, limits, mamResearchIds, schematicIds } = this.model();
    const request: PlanRequestDto = {
      targets: [{ itemId: item.id, ratePerMinute: this.maximise() ? MAXIMISE_PROPORTION : rate }],
      resourceLimits: limits.map(row => ({ itemId: row.itemId, ratePerMinute: row.rate })),
    };
    if (alternatesEnabled) {
      request.alternateRecipeIds = [...alternateIds];
    }
    // Deux sources de progression sont refusées (D-122) : la sauvegarde importée remplace les recherches du MAM.
    if (schematicIds !== null) {
      request.schematicIds = [...schematicIds];
    } else if (mamResearchIds.length > 0) {
      request.mamResearchIds = [...mamResearchIds];
    }
    this.state.calculate(request);
  }

  protected reset(): void {
    this.modeChosen = false;
    this.objective().reset(empty(this.resources()));
    this.resourcesOpen.set(false);
    this.mamResearchOpen.set(false);
    this.importedFrom.set(undefined);
    // Une lecture demandée avant la réinitialisation ne doit pas importer son relevé à son arrivée.
    this.mam()?.cancelImport();
    this.state.reset();
  }

  /**
   * Importe la progression d'une sauvegarde (D-122) : ses schematics remplacent les recherches du MAM, cochées ou non, et
   * ses alternatives de disque dur s'ajoutent aux chips cochées, sans rien décocher (D-34 : une alternative s'active, et
   * le switch passe donc à actif).
   */
  protected importProgress(report: FactoryReportDto): void {
    const { schematicIds, alternateRecipeIds } = report.progress;
    this.model.update(current => ({
      ...current,
      schematicIds: [...schematicIds],
      mamResearchIds: [],
      alternatesEnabled: true,
      alternateIds: [...new Set([...current.alternateIds, ...alternateRecipeIds])],
    }));
    this.importedFrom.set({ fileName: this.saveState.fileName(), progress: report.progress });
  }

  /** « Saisir à la main » : abandonne la progression importée, les cases du MAM reviennent vides. */
  protected enterProgressManually(): void {
    this.model.update(current => ({ ...current, schematicIds: null, mamResearchIds: [] }));
    this.importedFrom.set(undefined);
  }

  /** Erreur de champ du serveur, montrée tant que la valeur du champ est celle qui a été soumise. */
  private serverError(field: string, stillSubmitted: (submitted: PlanRequestDto | undefined) => boolean) {
    const message = this.state.fieldErrors()[field];
    return message && stillSubmitted(this.state.submitted()) ? { kind: 'server', message } : undefined;
  }

  /**
   * Erreur du serveur sur un plafond : son chemin suit la position dans `resourceLimits` envoyé, où seuls les plafonds
   * remplis figurent, et non la ligne affichée.
   */
  private limitServerError(itemId: string, rate: number) {
    const sent = this.state.submitted()?.resourceLimits ?? [];
    const index = sent.findIndex(limit => limit.itemId === itemId);
    if (index < 0) {
      return undefined;
    }
    return this.serverError(limitRateField(index), () => sent[index].ratePerMinute === rate);
  }
}

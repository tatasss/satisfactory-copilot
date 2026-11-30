import { Component, ElementRef, computed, effect, inject, input, model, output, signal, untracked, viewChild } from '@angular/core';
import { FieldTree } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatCheckbox } from '@angular/material/checkbox';
import { MatExpansionPanel, MatExpansionPanelHeader, MatExpansionPanelTitle } from '@angular/material/expansion';
import { MatIcon } from '@angular/material/icon';

import type { FactoryProgressDto, FactoryReportDto, MamTreeDto } from '../../../api/generated';
import { SaveState } from '../../../shared/savegame/save-state';

/**
 * Progression importée d'une sauvegarde (D-122), pour le résumé qui remplace les cases. Les deux champs manquent quand
 * le formulaire a été repris d'un instantané (D-103) : le fichier et son relevé ne sont pas gardés.
 */
export interface ImportedProgress {
  fileName?: string;
  progress?: FactoryProgressDto;
}

const plural = (count: number, word: string) => `${count} ${word}${count > 1 ? 's' : ''}`;

/**
 * Section repliable « Recherches du MAM » (D-99, D-101) : une case par recherche proposée, groupée par arbre dans
 * l'ordre reçu, avec en dessous les recettes qu'elle rend utilisables. Une recherche ne coche pas celles qui la
 * précèdent (D-94). Le champ des recherches cochées et l'état replié appartiennent au panneau Objectif, comme pour
 * « Mes ressources » (D-84). Chaque arbre se replie et se déplie (D-102) : tous repliés au départ, état propre au
 * composant, que « Réinitialiser » ne touche pas.
 *
 * Importer depuis une sauvegarde (D-122) : le bouton prend le relevé que `SaveState` a déjà, ou ouvre le sélecteur de
 * fichier, lit le `.sav` et importe quand le relevé arrive. Le composant ne fait qu'annoncer le relevé
 * ({@link importReport}) ; le panneau Objectif le met dans son formulaire. Une fois importée, la progression remplace les
 * cases par un résumé ({@link imported}) et « Saisir à la main » rend les cases.
 */
@Component({
  selector: 'app-mam-research',
  imports: [MatButton, MatCheckbox, MatExpansionPanel, MatExpansionPanelHeader, MatExpansionPanelTitle, MatIcon],
  templateUrl: './mam-research.html',
  styleUrl: './mam-research.scss',
})
export class MamResearch {
  readonly trees = input.required<MamTreeDto[]>();
  readonly selected = input.required<FieldTree<string[]>>();
  readonly open = model(false);
  /** Progression importée d'une sauvegarde ; `undefined` : saisie à la main, avec les cases. */
  readonly imported = input<ImportedProgress | undefined>(undefined);
  /** Le relevé dont le panneau doit importer la progression. */
  readonly importReport = output<FactoryReportDto>();
  /** « Saisir à la main » : le panneau abandonne la progression importée. */
  readonly enterManually = output<void>();

  private readonly save = inject(SaveState);

  /** Une lecture demandée ici attend son relevé ; elle n'importe qu'une fois, puis rend la main. */
  private readonly waiting = signal(false);
  /** Une lecture a été demandée ici : son erreur s'affiche, pas celle d'un fichier déposé ailleurs. */
  private readonly attempted = signal(false);

  protected readonly reading = computed(() => this.save.phase() === 'reading' || this.save.phase() === 'computing');

  /** Le bouton d'import, qui reçoit le focus quand « Saisir à la main » disparaît avec le résumé. */
  private readonly importButton = viewChild.required('importButton', { read: ElementRef<HTMLElement> });

  /**
   * Un relevé est là, ou le fichier d'un autre vient d'être lu : le bouton nomme alors le fichier et un second bouton
   * propose une autre sauvegarde. Les deux restent pendant la lecture, pour que le bouton qui a le focus ne disparaisse pas.
   */
  protected readonly known = computed(() => this.save.report() !== undefined || this.reading());

  protected readonly importLabel = computed(() => {
    const name = this.save.fileName();
    return this.known() && name ? `Importer « ${name} »` : 'Importer depuis une sauvegarde';
  });

  protected readonly importError = computed(() => {
    const problem = this.save.problem();
    if (!this.attempted() || this.save.phase() !== 'error' || !problem) {
      return undefined;
    }
    return problem.kind === 'read' ? problem.message : problem.problem.detail;
  });

  constructor() {
    effect(() => {
      if (!this.waiting()) {
        return;
      }
      const phase = this.save.phase();
      const report = this.save.report();
      if (phase === 'error') {
        this.waiting.set(false);
      } else if (phase === 'ready' && report) {
        this.waiting.set(false);
        // Le panneau écrit dans son formulaire : ses lectures ne doivent pas devenir des dépendances de l'effet.
        untracked(() => this.importReport.emit(report));
      }
    });
  }

  protected readonly checked = computed(() => new Set(this.selected()().value()));

  /** Ids des arbres dépliés (D-102). */
  protected readonly expandedTrees = signal<ReadonlySet<string>>(new Set());

  /** Suffixe du bouton de chaque arbre : « · 2 cochées » pour ses cases cochées, vide quand aucune. */
  protected readonly treeCounts = computed(
    () =>
      new Map(
        this.trees().map(tree => {
          const count = tree.researches.filter(research => this.checked().has(research.id)).length;
          return [tree.id, count === 0 ? '' : ` · ${count} cochée${count > 1 ? 's' : ''}`] as const;
        }),
      ),
  );

  /**
   * Noms des recettes de chaque recherche, pour le texte sous sa case ; absent quand il répéterait le nom de la
   * recherche (« Poudre noire » débloque « Poudre noire »), qui serait lu et affiché deux fois.
   */
  protected readonly recipeNames = computed(
    () =>
      new Map(
        this.trees().flatMap(tree =>
          tree.researches
            .map(research => [research.id, research.recipes.map(recipe => recipe.name).join(', ')] as const)
            .filter(([id, names]) => names !== tree.researches.find(research => research.id === id)?.name),
        ),
      ),
  );

  /** Phrase du résumé d'une progression importée (D-122) ; sans relevé, ce qu'on sait d'elle se réduit à son origine. */
  protected readonly summary = computed(() => {
    const imported = this.imported();
    if (!imported) {
      return undefined;
    }
    const origin = imported.fileName ? `de « ${imported.fileName} »` : 'de la sauvegarde';
    const { progress } = imported;
    if (!progress) {
      return 'Progression importée d’une sauvegarde.';
    }
    const tier =
      progress.highestTier === null
        ? undefined
        : `palier ${progress.highestTier} (${plural(progress.milestonesBought, 'jalon')} sur ${progress.milestonesTotal})`;
    const research = plural(progress.mamResearchCount, 'recherche') + ' du MAM';
    return `Progression ${origin} : ${tier ? `${tier}, ` : ''}${research}`;
  });

  /** En-tête : « Recherches du MAM · 2 cochées » dès qu'une case est cochée. */
  protected readonly title = computed(() => {
    if (this.imported()) {
      return 'Recherches du MAM · importées';
    }
    const count = this.checked().size;
    return count === 0 ? 'Recherches du MAM' : `Recherches du MAM · ${count} cochée${count > 1 ? 's' : ''}`;
  });

  /** Abandonne la lecture attendue (« Réinitialiser ») : son relevé, à son arrivée, n'importera rien. */
  cancelImport(): void {
    this.waiting.set(false);
    this.attempted.set(false);
  }

  /** « Saisir à la main » : le bouton disparaît avec le résumé, le focus passe au bouton d'import qui reste (WCAG 2.4.3). */
  protected enterByHand(): void {
    this.enterManually.emit();
    this.importButton().nativeElement.focus();
  }

  /** Ouvre le sélecteur de fichier, même quand un relevé est déjà là. */
  protected chooseOther(picker: HTMLInputElement): void {
    if (!this.reading()) {
      picker.click();
    }
  }

  /**
   * Importe le relevé déjà lu, sinon ouvre le sélecteur de fichier. Le bouton reste focalisable pendant la lecture
   * (`disabledInteractive`) : son clic est alors ignoré.
   */
  protected requestImport(picker: HTMLInputElement): void {
    if (this.reading()) {
      return;
    }
    const report = this.save.report();
    if (report) {
      this.importReport.emit(report);
    } else {
      picker.click();
    }
  }

  protected onFile(picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    // Vidé, le même fichier peut être choisi de nouveau (après une erreur de lecture, par exemple).
    picker.value = '';
    if (file) {
      this.attempted.set(true);
      this.waiting.set(true);
      this.save.read(file);
    }
  }

  protected toggleTree(id: string): void {
    this.expandedTrees.update(ids => {
      const next = new Set(ids);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  protected toggle(id: string, checked: boolean): void {
    this.selected()().value.update(ids =>
      checked ? (ids.includes(id) ? ids : [...ids, id]) : ids.filter(selected => selected !== id),
    );
  }
}

import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatSelectHarness } from '@angular/material/select/testing';

import { UNAVAILABLE_DETAIL } from '../../api/problem';
import { type AssistantExchange, type AssistantProblem, AssistantState } from '../assistant/assistant-state';
import { type FakeAssistantState, fakeAssistantState, visibleText } from '../test-helpers';
import { AssistantPanel } from './assistant-panel';

const exchange = (changes: Partial<AssistantExchange> = {}): AssistantExchange => ({
  id: 0,
  question: 'Où en est mon cuivre ?',
  answer: 'Il manque **2 /min**.',
  state: 'done',
  ...changes,
});

const problem = (changes: Partial<AssistantProblem> = {}): AssistantProblem => ({
  kind: 'busy',
  message: 'L’assistant est occupé.',
  retryable: true,
  fieldErrors: [],
  ...changes,
});

describe('AssistantPanel', () => {
  let assistant: FakeAssistantState & AssistantState;
  let fixture: ComponentFixture<AssistantPanel>;
  let element: HTMLElement;

  beforeEach(async () => {
    assistant = fakeAssistantState();
    TestBed.configureTestingModule({ providers: [{ provide: AssistantState, useValue: assistant }] });
    fixture = TestBed.createComponent(AssistantPanel);
    element = fixture.nativeElement;
    fixture.autoDetectChanges();
    await fixture.whenStable();
  });

  const settle = () => fixture.whenStable();
  const field = () => element.querySelector<HTMLTextAreaElement>('textarea')!;
  const button = (selector: string) => element.querySelector<HTMLButtonElement>(selector)!;
  const type = async (text: string) => {
    field().value = text;
    field().dispatchEvent(new Event('input'));
    await settle();
  };
  const press = (init: KeyboardEventInit) => {
    const event = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true, ...init });
    field().dispatchEvent(event);
    return event;
  };
  const show = async (...exchanges: AssistantExchange[]) => {
    assistant.exchanges.set(exchanges);
    await settle();
  };
  const selects = () => TestbedHarnessEnvironment.loader(fixture).getAllHarnesses(MatSelectHarness);
  const optionTexts = async (select: MatSelectHarness) =>
    Promise.all((await select.getOptions()).map(option => option.getText()));

  describe('sans clé et statut injoignable', () => {
    it('explique ANTHROPIC_API_KEY, le redémarrage et le README sans clé, et rappelle que le bilan reste utilisable', async () => {
      assistant.available.set(false);
      await settle();

      const text = visibleText(element);
      expect(text).toContain('ANTHROPIC_API_KEY');
      expect(text).toContain('.env');
      expect(text).toContain('redémarrez le back');
      expect(text).toContain('README');
      expect(text).toContain('Le bilan et les autres sections restent utilisables');
      expect(element.querySelector('textarea')).toBeNull();
      expect(element.querySelector('.thread')).toBeNull();
    });

    it('propose de réessayer quand le statut est injoignable', async () => {
      assistant.statusFailed.set(true);
      await settle();

      const banner = element.querySelector('app-problem-banner[role="alert"]')!;
      expect(visibleText(banner)).toContain(UNAVAILABLE_DETAIL);
      expect(element.querySelector('textarea')).toBeNull();

      banner.querySelector<HTMLButtonElement>('button')!.click();

      expect(assistant.reloadStatus).toHaveBeenCalledOnce();
    });

    it('attend le statut avec une barre de progression, sans chat', async () => {
      assistant.status.set(undefined);
      await settle();

      expect(element.querySelector('mat-progress-bar')).not.toBeNull();
      expect(element.querySelector('textarea')).toBeNull();
    });
  });

  describe('barre', () => {
    it('propose les modèles du statut par leur nom et les efforts en français', async () => {
      const [model, effort] = await selects();

      expect(await model.getValueText()).toBe('Sonnet 5.5');
      await model.open();
      expect(await optionTexts(model)).toEqual(['Sonnet 5.5', 'Haiku 5.5']);
      await model.close();

      expect(await effort.getValueText()).toBe('Moyen');
      await effort.open();
      expect(await optionTexts(effort)).toEqual(['Bas', 'Moyen', 'Élevé', 'Très élevé', 'Maximal']);
    });

    it('relaie le modèle et l’effort choisis à AssistantState', async () => {
      const [model, effort] = await selects();

      await model.clickOptions({ text: 'Haiku 5.5' });
      await effort.clickOptions({ text: 'Très élevé' });

      expect(assistant.setModel).toHaveBeenCalledExactlyOnceWith('haiku');
      expect(assistant.setEffort).toHaveBeenCalledExactlyOnceWith('xhigh');
    });

    it('n’active « Nouvelle conversation » qu’à partir d’un échange, et efface la conversation', async () => {
      expect(button('.new-conversation').disabled).toBe(true);

      await show(exchange());
      expect(button('.new-conversation').disabled).toBe(false);

      button('.new-conversation').click();
      expect(assistant.reset).toHaveBeenCalledOnce();
    });

    it('montre la ligne d’information de l’état', async () => {
      assistant.notice.set('Nouvelle sauvegarde : la conversation précédente a été effacée.');
      await settle();

      expect(visibleText(element.querySelector('.notice'))).toBe(
        'Nouvelle sauvegarde : la conversation précédente a été effacée.',
      );
    });
  });

  describe('saisie', () => {
    it('vide le textarea affiché (DOM) après Entrée, mesures de mise en page comprises', async () => {
      // jsdom ne mesure rien : sans hauteurs non nulles, cdkTextareaAutosize ne fait rien et ne reproduit pas le navigateur.
      const client = vi.spyOn(HTMLElement.prototype, 'clientHeight', 'get').mockReturnValue(24);
      const scroll = vi.spyOn(HTMLElement.prototype, 'scrollHeight', 'get').mockReturnValue(28);
      try {
        fixture.destroy();
        fixture = TestBed.createComponent(AssistantPanel);
        element = fixture.nativeElement;
        document.body.append(element);
        fixture.autoDetectChanges();
        await fixture.whenStable();
        await type('Combien de cuivre ?');

        press({});
        await settle();
        fixture.detectChanges();
        await settle();

        expect(assistant.ask).toHaveBeenCalledOnce();
        expect(field().value).toBe('');
      } finally {
        client.mockRestore();
        scroll.mockRestore();
      }
    });

    it('envoie la question avec Entrée et vide la saisie quand elle est acceptée', async () => {
      await type('Combien de cuivre ?');

      const event = press({});
      await settle();

      expect(assistant.ask).toHaveBeenCalledExactlyOnceWith('Combien de cuivre ?');
      expect(event.defaultPrevented).toBe(true);
      expect(field().value).toBe('');
    });

    it('garde la saisie quand AssistantState refuse la question', async () => {
      assistant.ask.mockReturnValue(false);
      await type('Combien de cuivre ?');

      press({});
      await settle();

      expect(assistant.ask).toHaveBeenCalledOnce();
      expect(field().value).toBe('Combien de cuivre ?');
    });

    it('n’envoie rien pendant une composition IME', async () => {
      await type('にほん');

      const event = press({ isComposing: true });
      const legacy = press({ keyCode: 229 });
      await settle();

      expect(assistant.ask).not.toHaveBeenCalled();
      expect(event.defaultPrevented).toBe(false);
      expect(legacy.defaultPrevented).toBe(false);
      expect(field().value).toBe('にほん');
    });

    it('compte les caractères face à la limite du statut, et la pose sur le champ', async () => {
      expect(visibleText(element.querySelector('.counter'))).toBe('0 / 2000');

      await type('Bonjour');

      expect(visibleText(element.querySelector('.counter'))).toBe('7 / 2000');
      expect(field().getAttribute('maxlength')).toBe('2000');
      expect(field().getAttribute('aria-label')).toBe('Question à l’assistant');
    });

    it('active « Envoyer » seulement avec une question non vide et si l’on peut poser une question', async () => {
      expect(button('.send').disabled).toBe(true);

      await type('   ');
      expect(button('.send').disabled).toBe(true);

      await type('Combien ?');
      expect(button('.send').disabled).toBe(false);

      assistant.canAsk.set(false);
      await settle();
      expect(button('.send').disabled).toBe(true);
    });

    it('envoie avec le bouton « Envoyer » et redonne le focus à la saisie', async () => {
      await type('Combien ?');

      button('.send').click();
      await settle();

      expect(assistant.ask).toHaveBeenCalledExactlyOnceWith('Combien ?');
      expect(field().value).toBe('');
      expect(document.activeElement).toBe(field());
    });

    it('remplace « Envoyer » par « Arrêter » pendant la réponse', async () => {
      assistant.streaming.set(true);
      await show(exchange({ state: 'streaming', answer: '' }));

      expect(element.querySelector('.send')).toBeNull();
      expect(visibleText(button('.stop'))).toContain('Arrêter');

      button('.stop').click();

      expect(assistant.stop).toHaveBeenCalledOnce();
    });
  });

  describe('fil', () => {
    it('est un journal sans région vivante, et annonce seulement la fin de la réponse', async () => {
      const thread = element.querySelector('.thread')!;
      expect(thread.getAttribute('role')).toBe('log');
      expect(thread.getAttribute('aria-live')).toBe('off');
      expect(thread.getAttribute('tabindex')).toBe('0');

      assistant.streaming.set(true);
      await show(exchange({ state: 'streaming', answer: 'Il manque' }));
      expect(visibleText(element.querySelector('[role="status"]'))).toBe('');

      await show(exchange());
      expect(visibleText(element.querySelector('[role="status"]'))).toBe('Réponse terminée.');
    });

    it('annonce une réponse coupée par la limite de tokens', async () => {
      await show(exchange({ stop: 'MAX_TOKENS' }));

      expect(visibleText(element.querySelector('[role="status"]'))).toBe('Réponse coupée.');
    });

    it('invite à poser une question quand la conversation est vide', () => {
      expect(visibleText(element.querySelector('.thread'))).toContain('Posez une question sur votre usine');
    });

    it('montre la question puis la réponse rendue en markdown', async () => {
      await show(exchange());

      expect(visibleText(element.querySelector('.question'))).toBe('Vous : Où en est mon cuivre ?');
      expect(element.querySelector('.markdown strong')!.textContent).toBe('2 /min');
    });

    it('rend un tableau markdown dans un conteneur défilant et focalisable', async () => {
      await show(exchange({ answer: '| Item | Net |\n| --- | --- |\n| Cuivre | -2 |' }));

      const wrapper = element.querySelector('.markdown .md-table')!;
      expect(wrapper.getAttribute('tabindex')).toBe('0');
      expect(wrapper.querySelectorAll('tbody tr')).toHaveLength(1);
      expect(visibleText(wrapper.querySelector('th'))).toBe('Item');
    });

    it('n’interprète pas le HTML écrit par le modèle', async () => {
      await show(exchange({ answer: '<img src=x onerror="alert(1)"> et <b>gras</b>' }));

      expect(element.querySelector('.markdown img')).toBeNull();
      expect(element.querySelector('.markdown b')).toBeNull();
    });

    it('suit un échange par son id : le texte qui s’allonge ne recrée pas l’échange', async () => {
      await show(exchange({ state: 'streaming', answer: 'Il' }));
      const article = element.querySelector('.exchange');

      await show(exchange({ state: 'streaming', answer: 'Il manque' }));

      expect(element.querySelector('.exchange')).toBe(article);
      expect(visibleText(element.querySelector('.markdown'))).toBe('Il manque');
    });

    it('affiche la ligne d’état de l’outil en cours, ou la réflexion tant que rien n’est arrivé', async () => {
      assistant.streaming.set(true);
      await show(exchange({ state: 'streaming', answer: '' }));
      expect(visibleText(element.querySelector('.progress'))).toContain('Réflexion…');

      await show(exchange({ state: 'streaming', answer: '', toolLabel: 'Calcul d’un plan…' }));
      expect(visibleText(element.querySelector('.progress'))).toContain('Calcul d’un plan…');

      await show(exchange({ state: 'streaming', answer: 'Voici' }));
      expect(element.querySelector('.progress')).toBeNull();
    });

    it('marque une réponse coupée', async () => {
      await show(exchange({ stop: 'MAX_TOKENS' }));

      expect(visibleText(element.querySelector('.mark'))).toBe('Réponse coupée');
    });

    it('écrit « coût inconnu (réponse arrêtée) » (mono, comme toute la ligne de coût) sous une réponse arrêtée sans usage', async () => {
      await show(exchange({ state: 'interrupted', answer: 'Il manque' }));

      const cost = element.querySelector('.cost')!;
      expect(visibleText(cost)).toBe('coût inconnu (réponse arrêtée)');
    });

    it('n’annonce pas dans la région vocale le problème déjà porté par un bandeau d’alerte', async () => {
      await show(exchange({ state: 'error', answer: '', problem: problem() }));

      expect(element.querySelector('app-problem-banner[role="alert"]')).not.toBeNull();
      expect(visibleText(element.querySelector('[role="status"]'))).toBe('');
    });

    it('marque une réponse interrompue', async () => {
      await show(exchange({ state: 'interrupted', answer: 'Il manque' }));

      expect(visibleText(element.querySelector('.mark'))).toBe('Réponse interrompue');
      expect(visibleText(element.querySelector('[role="status"]'))).toBe('Réponse interrompue.');
    });

    it('dit que l’assistant n’a pas pu répondre en cas de refus, sans bandeau d’erreur', async () => {
      const message = 'L’assistant n’a pas pu répondre à cette question.';
      await show(exchange({ answer: '', stop: 'REFUSAL', problem: problem({ kind: 'refusal', message, retryable: false }) }));

      expect(visibleText(element.querySelector('.mark'))).toBe(message);
      expect(element.querySelector('app-problem-banner')).toBeNull();
    });

    it('écrit la ligne de coût : modèle, outils et tokens, sans prix', async () => {
      const usage = { input: 1200, cacheRead: 34000, cacheWrite: 0, output: 560 };
      await show(exchange({ model: 'haiku', toolCalls: 2, usage }));

      expect(visibleText(element.querySelector('.cost'))).toBe(
        'Haiku 5.5 · 2 outils · entrée 1 200 · cache lu 34 000 · cache écrit 0 · sortie 560 tokens',
      );
    });

    it('n’écrit pas de ligne de coût quand il n’y a rien à dire', async () => {
      await show(exchange());

      expect(element.querySelector('.cost')).toBeNull();
    });
  });

  describe('erreurs', () => {
    it('affiche le message tel que le back l’écrit (délai compris, sans suffixe) et « Réessayer » sur le dernier échange', async () => {
      assistant.canRetry.set(true);
      await show(exchange({ state: 'error', answer: '', problem: problem({ message: 'Trop de demandes. Réessayez dans 30 s.', retryAfter: 30 }) }));

      const banner = element.querySelector('app-problem-banner[role="alert"]')!;
      expect(visibleText(banner)).toBe('error Trop de demandes. Réessayez dans 30 s. Réessayer');

      banner.querySelector<HTMLButtonElement>('.retry')!.click();

      expect(assistant.retry).toHaveBeenCalledOnce();
    });

    it('ne propose « Réessayer » que sur le dernier échange', async () => {
      assistant.canRetry.set(true);
      await show(
        exchange({ id: 0, state: 'error', answer: '', problem: problem() }),
        exchange({ id: 1, state: 'error', answer: '', problem: problem() }),
      );

      expect(element.querySelectorAll('app-problem-banner')).toHaveLength(2);
      expect(element.querySelectorAll('app-problem-banner .retry')).toHaveLength(1);
    });

    it('ne propose pas « Réessayer » quand l’état ne le permet pas', async () => {
      await show(exchange({ state: 'error', answer: '', problem: problem({ retryable: false }) }));

      expect(element.querySelector('app-problem-banner .retry')).toBeNull();
    });

    it('liste les erreurs de champ d’une requête invalide', async () => {
      const invalid = problem({
        kind: 'invalid-request',
        message: 'Requête invalide.',
        retryable: false,
        fieldErrors: [{ field: 'question', message: 'est trop longue' }],
      });
      await show(exchange({ state: 'error', answer: '', problem: invalid }));

      expect(visibleText(element.querySelector('.field-errors'))).toBe('question : est trop longue');
    });

    it('propose « Nouvelle conversation » quand la conversation est trop longue', async () => {
      const tooLong = problem({ kind: 'conversation-too-long', message: 'Conversation trop longue.', retryable: false });
      await show(exchange({ state: 'error', answer: '', problem: tooLong }));

      button('.problem-new-conversation').click();

      expect(assistant.reset).toHaveBeenCalledOnce();
    });

    it('garde le texte reçu d’une réponse interrompue par une erreur, avec la marque et le message', async () => {
      await show(exchange({ state: 'interrupted', answer: 'Il manque', problem: problem({ kind: 'stream' }) }));

      expect(visibleText(element.querySelector('.markdown'))).toBe('Il manque');
      expect(visibleText(element.querySelector('.mark'))).toBe('Réponse interrompue');
      expect(visibleText(element.querySelector('app-problem-banner'))).toContain('L’assistant est occupé.');
    });
  });

  describe('limite d’échanges', () => {
    it('dit la limite atteinte, désactive la saisie et propose « Nouvelle conversation »', async () => {
      assistant.canAsk.set(false);
      assistant.limitReached.set(true);
      await show(exchange());

      expect(visibleText(element.querySelector('.limit'))).toBe('Limite de 10 échanges atteinte. Nouvelle conversation');
      expect(field().disabled).toBe(true);

      button('.limit-new-conversation').click();

      expect(assistant.reset).toHaveBeenCalledOnce();
    });

    it('ne montre rien de la limite tant qu’elle n’est pas atteinte', async () => {
      await show(exchange());

      expect(element.querySelector('.limit')).toBeNull();
    });
  });

  describe('défilement du fil', () => {
    let thread: HTMLElement;
    let scrollTop: number;

    beforeEach(() => {
      // jsdom ne fait aucune mise en page : on pose la géométrie du fil (1000 px de contenu dans 200 px).
      thread = element.querySelector<HTMLElement>('.thread')!;
      scrollTop = 0;
      Object.defineProperty(thread, 'scrollHeight', { value: 1000, configurable: true });
      Object.defineProperty(thread, 'clientHeight', { value: 200, configurable: true });
      Object.defineProperty(thread, 'scrollTop', {
        get: () => scrollTop,
        set: (value: number) => (scrollTop = value),
        configurable: true,
      });
    });

    it('descend tout seul pendant la réponse', async () => {
      await show(exchange({ state: 'streaming', answer: 'Il' }));
      expect(scrollTop).toBe(1000);

      scrollTop = 0;
      await show(exchange({ state: 'streaming', answer: 'Il manque' }));
      expect(scrollTop).toBe(1000);
    });

    it('laisse l’utilisateur remonté lire plus haut, et reprend quand il revient en bas', async () => {
      await show(exchange({ state: 'streaming', answer: 'Il' }));

      scrollTop = 300;
      thread.dispatchEvent(new Event('scroll'));
      await show(exchange({ state: 'streaming', answer: 'Il manque' }));
      expect(scrollTop).toBe(300);

      scrollTop = 780;
      thread.dispatchEvent(new Event('scroll'));
      await show(exchange({ state: 'streaming', answer: 'Il manque 2' }));
      expect(scrollTop).toBe(1000);
    });

    it('redescend quand l’utilisateur pose lui-même une question', async () => {
      scrollTop = 300;
      thread.dispatchEvent(new Event('scroll'));
      await type('Et le fer ?');

      press({});
      await show(exchange({ id: 1, state: 'streaming', answer: '' }));

      expect(scrollTop).toBe(1000);
    });
  });
});

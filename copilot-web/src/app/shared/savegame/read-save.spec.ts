import { type ParsedSave, readSave } from './read-save';
import type { RawObject } from './extract-snapshot';

const MANAGER: RawObject = {
  typePath: '/Game/FactoryGame/Schematics/Progression/BP_SchematicManager.BP_SchematicManager_C',
  instanceName: 'Persistent_Level:PersistentLevel.BP_SchematicManager_C_1',
  properties: {
    mPurchasedSchematics: {
      values: [{ pathName: '/Game/FactoryGame/Schematics/Schematic_1-1.Schematic_1-1_C' }],
    },
  },
};

const save = (...objects: RawObject[]): ParsedSave => ({ levels: { Persistent_Level: { objects } } });
const bytes = new ArrayBuffer(8);

describe('readSave', () => {
  it('rend le relevé d’une sauvegarde lue par la bibliothèque', () => {
    expect(readSave(bytes, () => save(MANAGER))).toEqual({
      ok: true,
      snapshot: { machines: [], schematicIds: ['Schematic_1-1_C'] },
    });
  });

  it('réunit les objets de tous les niveaux', () => {
    const levels: ParsedSave = { levels: { A: { objects: [] }, B: { objects: [MANAGER] } } };

    expect(readSave(bytes, () => levels)).toMatchObject({ ok: true });
  });

  it('refuse un fichier que la bibliothèque ne lit pas : pas une sauvegarde', () => {
    const result = readSave(bytes, () => {
      throw new Error('en-tête illisible');
    });

    expect(result).toEqual({ ok: false, reason: 'not-a-save' });
  });

  it('refuse des octets quelconques avec la vraie bibliothèque', () => {
    expect(readSave(new ArrayBuffer(64))).toEqual({ ok: false, reason: 'not-a-save' });
  });

  it('refuse une sauvegarde sans gestionnaire de schematics : pas de progression', () => {
    expect(readSave(bytes, () => save())).toEqual({ ok: false, reason: 'no-progression' });
  });

  it('signale un échec quand l’extraction lève', () => {
    const broken = { levels: { A: null } } as unknown as ParsedSave;

    expect(readSave(bytes, () => broken)).toEqual({ ok: false, reason: 'failed' });
  });
});

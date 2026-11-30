import { type RawObject, extractSnapshot } from './extract-snapshot';

// Objets écrits à la main dans la forme que lit la bibliothèque (docs/web/sauvegarde.md).
const PERSISTENT = 'Persistent_Level:PersistentLevel.';

const typeOf = (name: string) => `/Game/FactoryGame/Buildable/Factory/${name}/Build_${name}.Build_${name}_C`;
const reference = (pathName: string) => ({ value: { levelName: 'Persistent_Level', pathName } });
const num = (value: number) => ({ value });

function stack(item: string, count: number) {
  const itemPath = item === '' ? '' : `/Game/FactoryGame/Resource/${item}/Desc_${item}.Desc_${item}_C`;
  return {
    properties: {
      Item: { value: { itemReference: { levelName: '', pathName: itemPath }, itemState: { hasValidStruct: false } } },
      NumItems: num(count),
    },
  };
}

function inventory(instanceName: string, stacks: ReturnType<typeof stack>[], allowed: string[] = []): RawObject {
  return {
    typePath: '/Script/FactoryGame.FGInventoryComponent',
    instanceName,
    properties: {
      mInventoryStacks: { values: stacks },
      ...(allowed.length > 0
        ? { mAllowedItemDescriptors: { values: allowed.map(item => ({ levelName: '', pathName: item })) } }
        : {}),
    },
  };
}

function powerInfo(instanceName: string, properties: Record<string, unknown>): RawObject {
  return { typePath: '/Script/FactoryGame.FGPowerInfoComponent', instanceName, properties };
}

function entity(
  name: string,
  index: number,
  properties: Record<string, unknown>,
  translation = { x: 100, y: -200, z: 300 },
): RawObject {
  return {
    typePath: typeOf(name),
    instanceName: `${PERSISTENT}Build_${name}_C_${index}`,
    properties,
    transform: { translation },
  };
}

const MANAGER: RawObject = {
  typePath: '/Game/FactoryGame/Schematics/Progression/BP_SchematicManager.BP_SchematicManager_C',
  instanceName: `${PERSISTENT}BP_SchematicManager_C_1`,
  properties: {
    mPurchasedSchematics: {
      values: [
        { levelName: '', pathName: '/Game/FactoryGame/Schematics/Schematic_StartingRecipes.Schematic_StartingRecipes_C' },
        { levelName: '', pathName: '/Game/FactoryGame/Schematics/Progression/Schematic_1-1.Schematic_1-1_C' },
      ],
    },
  },
};

/** Constructeur à recette, avec ses composants (entrée, sortie, puissance) rangés à côté. */
function constructorWith(
  overrides: Record<string, unknown> = {},
  inputs = [stack('OreIron', 30)],
  outputs = [stack('IronPlate', 12)],
): RawObject[] {
  const machine = entity('ConstructorMk1', 1, {
    mCurrentRecipe: reference('/Game/FactoryGame/Recipes/Constructor/Recipe_IronPlate.Recipe_IronPlate_C'),
    mInputInventory: reference(`${PERSISTENT}Build_ConstructorMk1_C_1.InputInventory`),
    mOutputInventory: reference(`${PERSISTENT}Build_ConstructorMk1_C_1.OutputInventory`),
    mPowerInfo: reference(`${PERSISTENT}Build_ConstructorMk1_C_1.powerInfo`),
    mLastProductivityMeasurementProduceDuration: num(150),
    mLastProductivityMeasurementDuration: num(300),
    ...overrides,
  });
  return [
    machine,
    inventory(`${machine.instanceName}.InputInventory`, inputs),
    inventory(`${machine.instanceName}.OutputInventory`, outputs),
    powerInfo(`${machine.instanceName}.powerInfo`, { mTargetConsumption: num(4) }),
  ];
}

function machinesOf(objects: RawObject[]) {
  return extractSnapshot([MANAGER, ...objects])?.machines ?? [];
}

describe('extractSnapshot', () => {
  it('lit les schematics achetés : le dernier segment de chaque chemin', () => {
    expect(extractSnapshot([MANAGER])).toEqual({
      machines: [],
      schematicIds: ['Schematic_StartingRecipes_C', 'Schematic_1-1_C'],
    });
  });

  it('ne rend rien sans gestionnaire de schematics : la sauvegarde n’a pas de progression', () => {
    expect(extractSnapshot(constructorWith())).toBeUndefined();
    expect(extractSnapshot([])).toBeUndefined();
  });

  it('rend une liste de schematics vide quand le gestionnaire n’en porte aucun', () => {
    const empty: RawObject = { ...MANAGER, properties: {} };

    expect(extractSnapshot([empty])).toEqual({ machines: [], schematicIds: [] });
  });

  it('lit une machine à recette : classe, recette, horloge, productivité, position et piles', () => {
    const [machine] = machinesOf(constructorWith({ mCurrentPotential: num(1.5) }));

    expect(machine).toEqual({
      kind: 'PRODUCTION',
      machineId: 'Build_ConstructorMk1_C',
      recipeId: 'Recipe_IronPlate_C',
      clock: 1.5,
      productivity: 0.5,
      position: { x: 100, y: -200, z: 300 },
      inputs: [{ itemId: 'Desc_OreIron_C', count: 30 }],
      outputs: [{ itemId: 'Desc_IronPlate_C', count: 12 }],
      instantMW: 4,
    });
  });

  it('prend une horloge de 1 quand mCurrentPotential est absent (valeur par défaut)', () => {
    expect(machinesOf(constructorWith())[0].clock).toBe(1);
  });

  it('ne mesure pas la productivité sans durée, ou avec une durée nulle', () => {
    const absent = machinesOf(constructorWith({ mLastProductivityMeasurementDuration: undefined }))[0];
    const zero = machinesOf(constructorWith({ mLastProductivityMeasurementDuration: num(0) }))[0];

    expect(absent).not.toHaveProperty('productivity');
    expect(zero).not.toHaveProperty('productivity');
  });

  it('compte 0 de productivité quand le temps produit est absent mais la durée présente', () => {
    const [machine] = machinesOf(constructorWith({ mLastProductivityMeasurementProduceDuration: undefined }));

    expect(machine.productivity).toBe(0);
  });

  it('ramène la productivité dans [0 ; 1], le serveur refusant au-delà de 1,05', () => {
    const over = machinesOf(
      constructorWith({
        mLastProductivityMeasurementProduceDuration: num(330),
        mLastProductivityMeasurementDuration: num(300),
      }),
    )[0];
    const negative = machinesOf(constructorWith({ mLastProductivityMeasurementProduceDuration: num(-30) }))[0];

    expect(over.productivity).toBe(1);
    expect(negative.productivity).toBe(0);
  });

  it('garde une machine construite sans recette : PRODUCTION, sans recipeId, avec ses inventaires', () => {
    const [machine] = machinesOf(constructorWith({ mCurrentRecipe: undefined }, [], []));

    expect(machine.kind).toBe('PRODUCTION');
    expect(machine).not.toHaveProperty('recipeId');
    expect(machine.inputs).toEqual([]);
  });

  it('ignore les emplacements vides et les piles à zéro', () => {
    const [machine] = machinesOf(
      constructorWith({}, [stack('', 0), stack('OreIron', 0), stack('OreIron', 5)], [stack('', 0)]),
    );

    expect(machine.inputs).toEqual([{ itemId: 'Desc_OreIron_C', count: 5 }]);
    expect(machine.outputs).toEqual([]);
  });

  it('ignore une pile dont le nombre n’est pas fini', () => {
    const [machine] = machinesOf(
      constructorWith({}, [stack('OreIron', Number.NaN), stack('OreIron', Number.POSITIVE_INFINITY), stack('OreIron', 2)]),
    );

    expect(machine.inputs).toEqual([{ itemId: 'Desc_OreIron_C', count: 2 }]);
  });

  it('rend des piles vides quand l’inventaire est introuvable', () => {
    const [machine] = machinesOf(constructorWith().slice(0, 1));

    expect(machine.inputs).toEqual([]);
    expect(machine.outputs).toEqual([]);
  });

  describe('extracteurs', () => {
    const miner = (withInventory: boolean) => {
      const machine = entity('MinerMk2', 7, {
        mExtractableResource: reference(`${PERSISTENT}BP_ResourceNode584`),
        mPowerInfo: reference(`${PERSISTENT}Build_MinerMk2_C_7.powerInfo`),
        mCurrentPotential: num(2),
        mLastProductivityMeasurementProduceDuration: num(300),
        mLastProductivityMeasurementDuration: num(300),
      });
      const allowed = ['/Game/FactoryGame/Resource/RawResources/OreIron/Desc_OreIron.Desc_OreIron_C'];
      return [
        machine,
        ...(withInventory ? [inventory(`${machine.instanceName}.OutputInventory`, [], allowed)] : []),
        powerInfo(`${machine.instanceName}.powerInfo`, { mTargetConsumption: num(12) }),
      ];
    };

    it('lit la ressource : le premier item autorisé du composant OutputInventory, même vide', () => {
      const [machine] = machinesOf(miner(true));

      expect(machine).toMatchObject({
        kind: 'EXTRACTION',
        machineId: 'Build_MinerMk2_C',
        resourceItemId: 'Desc_OreIron_C',
        clock: 2,
        productivity: 1,
      });
      expect(machine).not.toHaveProperty('recipeId');
    });

    it('laisse la ressource absente quand l’inventaire de sortie manque', () => {
      expect(machinesOf(miner(false))[0]).not.toHaveProperty('resourceItemId');
    });
  });

  describe('générateurs', () => {
    it('reconnaît un générateur à son inventaire de carburant, avec sa capacité dynamique', () => {
      const generator = entity('GeneratorCoal', 3, {
        mFuelInventory: reference(`${PERSISTENT}Build_GeneratorCoal_C_3.FuelInventory`),
        mPowerInfo: reference(`${PERSISTENT}Build_GeneratorCoal_C_3.powerInfo`),
        mCurrentPotential: num(2),
      });
      const power = powerInfo(`${generator.instanceName}.powerInfo`, { mDynamicProductionCapacity: num(150) });

      expect(machinesOf([generator, power])[0]).toMatchObject({
        kind: 'GENERATION',
        machineId: 'Build_GeneratorCoal_C',
        clock: 2,
        capacityMW: 150,
      });
    });

    it('reconnaît un générateur sans carburant à sa seule capacité dynamique (solaire, géothermie)', () => {
      const generator = entity('GeneratorGeoThermal', 4, {
        mPowerInfo: reference(`${PERSISTENT}Build_GeneratorGeoThermal_C_4.powerInfo`),
      });
      const power = powerInfo(`${generator.instanceName}.powerInfo`, { mDynamicProductionCapacity: num(0) });

      expect(machinesOf([generator, power])[0]).toMatchObject({ kind: 'GENERATION', capacityMW: 0 });
    });
  });

  describe('consommateurs', () => {
    it('range une pompe de pipeline en CONSUMER avec sa consommation à l’instant', () => {
      const pump = entity('PipelinePump', 5, {
        mPowerInfo: reference(`${PERSISTENT}Build_PipelinePump_C_5.powerInfo`),
      });
      const power = powerInfo(`${pump.instanceName}.powerInfo`, { mTargetConsumption: num(4) });

      const [machine] = machinesOf([pump, power]);

      expect(machine).toMatchObject({
        kind: 'CONSUMER',
        machineId: 'Build_PipelinePump_C',
        instantMW: 4,
        inputs: [],
        outputs: [],
      });
      expect(machine).not.toHaveProperty('capacityMW');
    });
  });

  describe('objets qui ne sont pas des machines', () => {
    it('ignore un objet sans recette, sans ressource, sans carburant et sans puissance (un mur)', () => {
      const wall = entity('Wall', 9, { mBuiltWithRecipe: reference('/Game/Recipes/Recipe_Wall.Recipe_Wall_C') });

      expect(machinesOf([wall])).toEqual([]);
    });

    it('ignore un objet dont la puissance ne porte aucune consommation ni production', () => {
      const pole = entity('PowerPole', 10, { mPowerInfo: reference(`${PERSISTENT}Build_PowerPole_C_10.powerInfo`) });
      const power = powerInfo(`${pole.instanceName}.powerInfo`, {});

      expect(machinesOf([pole, power])).toEqual([]);
    });

    it('ignore un composant, qui n’a pas de position, même s’il porte des propriétés de machine', () => {
      const component: RawObject = { ...constructorWith()[0], transform: undefined };

      expect(machinesOf([component])).toEqual([]);
    });

    it('ignore un objet sans propriétés', () => {
      const bare: RawObject = { typePath: typeOf('Wall'), instanceName: 'Wall', transform: { translation: {} } };

      expect(machinesOf([bare])).toEqual([]);
    });
  });

  it('range les machines dans l’ordre de la sauvegarde', () => {
    const second = entity('ConstructorMk1', 2, {
      mCurrentRecipe: reference('/Game/FactoryGame/Recipes/Constructor/Recipe_IronRod.Recipe_IronRod_C'),
    });

    const ids = machinesOf([...constructorWith(), second]).map(machine => machine.recipeId);

    expect(ids).toEqual(['Recipe_IronPlate_C', 'Recipe_IronRod_C']);
  });

  it('ne lève pas sur une propriété à la forme inattendue', () => {
    const odd = entity('ConstructorMk1', 8, {
      mCurrentRecipe: 'pas un objet',
      mCurrentPotential: { value: 'trois' },
      mInputInventory: null,
      mLastProductivityMeasurementDuration: num(Number.NaN),
    });

    expect(machinesOf([odd])[0]).toMatchObject({ kind: 'PRODUCTION', clock: 1 });
  });
});

import type { FactorySnapshotDto, SnapshotMachineDto, SnapshotStackDto } from '../../api/generated';

/**
 * Objet lu par `@etothepii/satisfactory-file-parser`, réduit à ce que l'extracteur consulte (D-114). Les types de la
 * bibliothèque (`SaveEntity`, `SaveComponent`) s'y rangent tels quels ; l'extracteur n'importe pas la bibliothèque et
 * se teste sur des objets écrits à la main. Les propriétés et la transformation sont lues par chemin ({@link at}) :
 * une forme inattendue donne `undefined`, jamais une exception.
 */
export interface RawObject {
  /** Chemin de la classe, par exemple `/Game/FactoryGame/Buildable/…/Build_SmelterMk1.Build_SmelterMk1_C`. */
  typePath: string;
  /** Nom unique de l'instance ; ses composants (`<instance>.OutputInventory`) en sont des sous-noms. */
  instanceName: string;
  /** Propriétés lues, absentes quand elles valent leur défaut. */
  properties?: Readonly<Record<string, unknown>>;
  /** Transformation de l'entité (`translation` en centimètres) ; les composants n'en ont pas. */
  transform?: unknown;
}

const SCHEMATIC_MANAGER = 'BP_SchematicManager_C';

/**
 * Relevé d'usine d'une sauvegarde (D-114, `docs/web/sauvegarde.md`) : les machines et les schematics achetés.
 * `undefined` quand la sauvegarde n'a pas de gestionnaire de schematics, donc pas de progression.
 */
export function extractSnapshot(objects: readonly RawObject[]): FactorySnapshotDto | undefined {
  const manager = objects.find(object => lastSegment(object.typePath) === SCHEMATIC_MANAGER);
  if (!manager) {
    return undefined;
  }
  const byName = new Map(objects.map(object => [object.instanceName, object]));
  const machines: SnapshotMachineDto[] = [];
  for (const object of objects) {
    const machine = toMachine(object, byName);
    if (machine) {
      machines.push(machine);
    }
  }
  return { machines, schematicIds: schematicIds(manager) };
}

function schematicIds(manager: RawObject): string[] {
  const purchased = at(manager.properties, 'mPurchasedSchematics', 'values');
  if (!Array.isArray(purchased)) {
    return [];
  }
  return purchased.flatMap(reference => {
    const path = at(reference, 'pathName');
    return typeof path === 'string' && path !== '' ? [lastSegment(path)] : [];
  });
}

/** La machine que représente l'objet, ou `undefined` si ce n'en est pas une (voir {@link kindOf}). */
function toMachine(object: RawObject, byName: ReadonlyMap<string, RawObject>): SnapshotMachineDto | undefined {
  const properties = object.properties;
  const position = positionOf(object.transform);
  if (!properties || !position) {
    return undefined;
  }
  const power = componentOf(properties['mPowerInfo'], byName)?.properties;
  const kind = kindOf(properties, power);
  if (!kind) {
    return undefined;
  }
  const machine: SnapshotMachineDto = {
    kind,
    machineId: lastSegment(object.typePath),
    clock: numberAt(properties, 'mCurrentPotential') ?? 1,
    position,
    inputs: stacksOf(componentOf(properties['mInputInventory'], byName)),
    outputs: stacksOf(componentOf(properties['mOutputInventory'], byName)),
  };
  const productivity = productivityOf(properties);
  if (productivity !== undefined) {
    machine.productivity = productivity;
  }
  const recipe = at(properties, 'mCurrentRecipe', 'value', 'pathName');
  if (kind === 'PRODUCTION' && typeof recipe === 'string' && recipe !== '') {
    machine.recipeId = lastSegment(recipe);
  }
  if (kind === 'EXTRACTION') {
    const resource = resourceOf(object, byName);
    if (resource !== undefined) {
      machine.resourceItemId = resource;
    }
  }
  const capacity = numberAt(power, 'mDynamicProductionCapacity');
  if (capacity !== undefined) {
    machine.capacityMW = capacity;
  }
  const instant = numberAt(power, 'mTargetConsumption');
  if (instant !== undefined) {
    machine.instantMW = instant;
  }
  return machine;
}

/**
 * Famille de la machine, d'après les propriétés que la sauvegarde lui donne ; la première règle qui s'applique
 * l'emporte. Une machine construite sans recette n'a pas de `mCurrentRecipe` mais garde ses inventaires.
 */
function kindOf(
  properties: Readonly<Record<string, unknown>>,
  power: Readonly<Record<string, unknown>> | undefined,
): SnapshotMachineDto['kind'] | undefined {
  if (has(properties, 'mCurrentRecipe') || has(properties, 'mInputInventory')) {
    return 'PRODUCTION';
  }
  if (has(properties, 'mExtractableResource')) {
    return 'EXTRACTION';
  }
  if (has(properties, 'mFuelInventory') || has(power, 'mDynamicProductionCapacity')) {
    return 'GENERATION';
  }
  return has(power, 'mTargetConsumption') ? 'CONSUMER' : undefined;
}

/** Item extrait : le premier descripteur autorisé de l'inventaire de sortie, présent même quand il est vide. */
function resourceOf(object: RawObject, byName: ReadonlyMap<string, RawObject>): string | undefined {
  const output = byName.get(object.instanceName + '.OutputInventory');
  const path = at(output?.properties, 'mAllowedItemDescriptors', 'values', '0', 'pathName');
  return typeof path === 'string' && path !== '' ? lastSegment(path) : undefined;
}

/**
 * Productivité mesurée : temps produit sur durée de la fenêtre (D-116). Un temps produit absent vaut 0 ; sans durée
 * (ou à durée nulle), la machine n'a pas été mesurée.
 */
function productivityOf(properties: Readonly<Record<string, unknown>>): number | undefined {
  const duration = numberAt(properties, 'mLastProductivityMeasurementDuration');
  if (duration === undefined || duration <= 0) {
    return undefined;
  }
  const ratio = (numberAt(properties, 'mLastProductivityMeasurementProduceDuration') ?? 0) / duration;
  // Le back refuse un rapport au-delà de 1,05 et rejette alors tout le relevé : on le ramène dans [0 ; 1].
  return Math.min(1, Math.max(0, ratio));
}

/** Piles non vides d'un inventaire : l'item (dernier segment de sa classe) et `NumItems`. */
function stacksOf(inventory: RawObject | undefined): SnapshotStackDto[] {
  const stacks = at(inventory?.properties, 'mInventoryStacks', 'values');
  if (!Array.isArray(stacks)) {
    return [];
  }
  return stacks.flatMap(stack => {
    const item = at(stack, 'properties', 'Item', 'value', 'itemReference', 'pathName');
    const count = at(stack, 'properties', 'NumItems', 'value');
    return typeof item === 'string' && item !== '' && isFiniteNumber(count) && count > 0
      ? [{ itemId: lastSegment(item), count }]
      : [];
  });
}

function positionOf(transform: unknown): SnapshotMachineDto['position'] | undefined {
  const x = at(transform, 'translation', 'x');
  const y = at(transform, 'translation', 'y');
  const z = at(transform, 'translation', 'z');
  return isFiniteNumber(x) && isFiniteNumber(y) && isFiniteNumber(z) ? { x, y, z } : undefined;
}

/** Objet pointé par une propriété de référence (`{ value: { pathName } }`). */
function componentOf(reference: unknown, byName: ReadonlyMap<string, RawObject>): RawObject | undefined {
  const path = at(reference, 'value', 'pathName');
  return typeof path === 'string' ? byName.get(path) : undefined;
}

/** Dernier segment d'un chemin de classe : `…/Recipe_IngotIron.Recipe_IngotIron_C` donne `Recipe_IngotIron_C`. */
function lastSegment(path: string): string {
  return path.slice(path.lastIndexOf('.') + 1);
}

function has(properties: Readonly<Record<string, unknown>> | undefined, name: string): boolean {
  return properties?.[name] !== undefined;
}

/** Valeur numérique de la propriété `name` (`{ value: 4 }`). */
function numberAt(properties: Readonly<Record<string, unknown>> | undefined, name: string): number | undefined {
  const value = at(properties, name, 'value');
  return isFiniteNumber(value) ? value : undefined;
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value);
}

/** Lit `root.a.b.c` sans jamais lever : `undefined` dès qu'un maillon manque. */
function at(root: unknown, ...path: string[]): unknown {
  let current = root;
  for (const key of path) {
    if (typeof current !== 'object' || current === null) {
      return undefined;
    }
    current = (current as Record<string, unknown>)[key];
  }
  return current;
}

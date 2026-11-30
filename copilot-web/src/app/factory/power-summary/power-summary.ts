import { Component, computed, input } from '@angular/core';

import type { FactoryPowerDto } from '../../api/generated';
import { formatMegawatts, formatSignedMegawatts } from '../../shared/format/factory-format';
import { formatPower } from '../../shared/format/format';

interface BreakdownRow {
  readonly key: string;
  readonly count: string;
  readonly name: string;
  readonly value: string;
  readonly hint: string;
}

/** Plage « 590 – 630 MW », ou « 610 MW » quand les deux bornes sont égales. */
const range = (min: number, max: number) =>
  formatPower({ min, max: formatMegawatts(min) === formatMegawatts(max) ? min : max }, false);

/** Libellé d'une machine ou d'un générateur : son nom, ou son id signalé absent des données du jeu. */
const labelOf = (id: string, name: string | null) => name ?? `${id} (absent des données du jeu)`;

/**
 * Bloc 3 de « Mon usine » : électricité (D-115, D-124). Trois cartes (produite, consommée, écart), puis la répartition
 * par générateur et par machine. La consommation est une plage quand une machine a une puissance variable (D-10).
 * Les machines et générateurs non mesurés n'entrent dans aucun total : leur note les compte à part.
 */
@Component({
  selector: 'app-power-summary',
  templateUrl: './power-summary.html',
  styleUrl: './power-summary.scss',
})
export class PowerSummary {
  readonly power = input.required<FactoryPowerDto>();

  protected readonly produced = computed(() => formatMegawatts(this.power().producedMW));
  protected readonly capacity = computed(() => `capacité ${formatMegawatts(this.power().capacityMW)}`);
  protected readonly consumed = computed(() => range(this.power().consumedMinMW, this.power().consumedMaxMW));
  protected readonly clocked = computed(() => `à l’horloge : ${range(this.power().clockedMinMW, this.power().clockedMaxMW)}`);
  protected readonly variable = computed(
    () => formatMegawatts(this.power().consumedMinMW) !== formatMegawatts(this.power().consumedMaxMW),
  );
  protected readonly balance = computed(() => formatSignedMegawatts(this.power().balanceMW));
  protected readonly deficit = computed(() => this.power().balanceMW < 0);

  protected readonly production = computed<BreakdownRow[]>(() =>
    this.power().production.map(generator => ({
      key: generator.machineId,
      count: `${generator.count} ×`,
      name: labelOf(generator.machineId, generator.machineName),
      value: formatMegawatts(generator.producedMW),
      hint: `capacité ${formatMegawatts(generator.capacityMW)}`,
    })),
  );

  protected readonly consumption = computed<BreakdownRow[]>(() =>
    this.power().consumption.map(machine => ({
      key: machine.machineId,
      count: `${machine.count} ×`,
      name: labelOf(machine.machineId, machine.machineName),
      value: range(machine.minMW, machine.maxMW),
      hint: '',
    })),
  );

  /** Générateurs et machines non mesurés (machine posée juste avant la sauvegarde), comptés à part. */
  protected readonly unmeasured = computed(() => {
    const power = this.power();
    const parts: string[] = [];
    if (power.unmeasuredClockedMaxMW > 0) {
      parts.push(`des machines (${range(power.unmeasuredClockedMinMW, power.unmeasuredClockedMaxMW)} à l’horloge)`);
    }
    if (power.unmeasuredCapacityMW > 0) {
      parts.push(`des générateurs (${formatMegawatts(power.unmeasuredCapacityMW)} de capacité)`);
    }
    return parts.join(', ');
  });
}

import { Pipe, PipeTransform } from '@angular/core';

import type { PowerDto } from '../../api/generated';
import { type ItemForm, formatNumber, formatPercent, formatPower, formatRate, formatScale, rateUnit } from './format';

// Pipes purs des templates : de simples enveloppes des fonctions de format.ts, testées là-bas.

@Pipe({ name: 'frNumber' })
export class FrNumberPipe implements PipeTransform {
  transform(value: number): string {
    return formatNumber(value);
  }
}

@Pipe({ name: 'rate' })
export class RatePipe implements PipeTransform {
  transform(ratePerMinute: number, form: ItemForm): string {
    return formatRate(ratePerMinute, form);
  }
}

@Pipe({ name: 'power' })
export class PowerPipe implements PipeTransform {
  transform(power: PowerDto, approximate = true): string {
    return formatPower(power, approximate);
  }
}

@Pipe({ name: 'frPercent' })
export class FrPercentPipe implements PipeTransform {
  transform(percent: number): string {
    return formatPercent(percent);
  }
}

@Pipe({ name: 'rateUnit' })
export class RateUnitPipe implements PipeTransform {
  transform(form: ItemForm): string {
    return rateUnit(form);
  }
}

@Pipe({ name: 'scale' })
export class ScalePipe implements PipeTransform {
  transform(scale: number): string {
    return formatScale(scale);
  }
}

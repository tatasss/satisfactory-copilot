import { Component, computed, input } from '@angular/core';
import { FFlowModule } from '@foblex/flow';

import type { GraphNode as GraphNodeModel, Orientation } from '../plan-layout';

/**
 * Un nœud du graphe (D-40, D-44) : étape, ressource brute ou sous-produit. Porte ses deux connecteurs, à gauche et à
 * droite en horizontal, en haut et en bas en vertical. La directive `fNode` est posée sur l'hôte par `plan-graph`.
 */
@Component({
  selector: 'app-graph-node',
  imports: [FFlowModule],
  templateUrl: './graph-node.html',
  styleUrl: './graph-node.scss',
  host: {
    '[class]': 'hostClass()',
    '[style.width.px]': 'node().width',
    '[style.height.px]': 'node().height',
  },
})
export class GraphNode {
  readonly node = input.required<GraphNodeModel>();
  readonly orientation = input.required<Orientation>();

  protected readonly hostClass = computed(() => {
    const node = this.node();
    const objective = node.kind !== 'byProduct' && node.objective ? ' objective' : '';
    return `graph-node ${node.kind}${objective} ${this.orientation()}`;
  });
}

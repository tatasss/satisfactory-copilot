import { Component } from '@angular/core';
import { MatIcon } from '@angular/material/icon';

/** Emplacement de la vue Graphe, hors périmètre de la v1. */
@Component({
  selector: 'app-graph-placeholder',
  imports: [MatIcon],
  templateUrl: './graph-placeholder.html',
  styleUrl: './graph-placeholder.scss',
})
export class GraphPlaceholder {}

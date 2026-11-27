import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

import { TopBar } from './shell/top-bar/top-bar';

/** Coquille de l'application : barre du haut et écran routé. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, TopBar],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {}

import { Routes } from '@angular/router';
import { Dashboard } from './dashboard/dashboard.component';
import { SetupWizard } from './setup-wizard/setup-wizard.component';

export const routes: Routes = [
  { path: '', redirectTo: 'dashboard', pathMatch: 'full' },
  { path: 'dashboard', component: Dashboard },
  { path: 'setup', component: SetupWizard },
];

import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { timer } from 'rxjs';
import {
  ENVIRONMENT_CHECKS,
  PROVISION_LOG_LINES,
  SETUP_WIZARD_STEPS,
  SetupWizardStep,
} from './setup-wizard.model';

@Component({
  selector: 'app-setup-wizard',
  imports: [FormsModule, RouterLink],
  templateUrl: './setup-wizard.component.html',
  styleUrl: './setup-wizard.component.scss',
})
export class SetupWizard {
  private readonly destroyRef = inject(DestroyRef);

  protected readonly steps = SETUP_WIZARD_STEPS;
  protected readonly environmentChecks = ENVIRONMENT_CHECKS;
  protected readonly provisionLogs = PROVISION_LOG_LINES;
  protected readonly currentStep = signal<SetupWizardStep>('welcome');

  protected readonly facilityId = signal('FAC-A7X2M9');
  protected readonly activationCode = signal('CLEV-8X4M-PN2R');

  protected startSetup(): void {
    this.currentStep.set('environment');
  }

  protected goToCredentials(): void {
    this.currentStep.set('credentials');
  }

  protected goBackToEnvironment(): void {
    this.currentStep.set('environment');
  }

  protected startProvisioning(): void {
    this.currentStep.set('provisioning');

    timer(2200)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.currentStep.set('complete'));
  }

  protected isStepComplete(stepId: number): boolean {
    const step = this.currentStep();

    if (step === 'complete') {
      return true;
    }

    if (step === 'provisioning') {
      return stepId <= 2;
    }

    if (step === 'credentials') {
      return stepId === 1;
    }

    return false;
  }

  protected isStepActive(stepId: number): boolean {
    const step = this.currentStep();

    if (step === 'environment') {
      return stepId === 1;
    }

    if (step === 'credentials') {
      return stepId === 2;
    }

    if (step === 'provisioning') {
      return stepId === 3;
    }

    return false;
  }
}

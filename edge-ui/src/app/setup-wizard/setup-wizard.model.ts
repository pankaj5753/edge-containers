export type SetupWizardStep = 'welcome' | 'environment' | 'credentials' | 'provisioning' | 'complete';

export interface SetupCheckItem {
  label: string;
  status: string;
}

export const SETUP_WIZARD_STEPS = [
  { id: 1, label: 'Environment Health' },
  { id: 2, label: 'Activation Credentials' },
  { id: 3, label: 'Provisioning' },
] as const;

export const ENVIRONMENT_CHECKS: SetupCheckItem[] = [
  { label: 'Containers · edge-agent, edge-db, nginx', status: '3 / 3 healthy' },
  { label: 'Bind port 443 · claimed on 10.84.12.40', status: 'Listening' },
  { label: 'TLS bundle · /certs mount', status: 'Valid · CN matches' },
  { label: 'Data volume · edge-data', status: 'Mounted · 240 GB free' },
  { label: 'Outbound HTTPS · 7 S+N cloud domains', status: '7 / 7 reachable' },
];

export const PROVISION_LOG_LINES = [
  { text: '[✓] WAF gate · request accepted', state: 'pass' as const },
  { text: '[✓] Facility lookup · FAC-A7X2M9 found', state: 'pass' as const },
  { text: '[✓] Activation code · hash verified, not expired', state: 'pass' as const },
  { text: '[✓] Cognito App Client created · snn-edge-fac-a7x2m9', state: 'pass' as const },
  { text: '[✓] Client secret stored in AWS Secrets Manager', state: 'pass' as const },
  { text: '[•] Receiving credentials...', state: 'live' as const },
];

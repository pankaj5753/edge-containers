export type EnvironmentName = 'dev' | 'qa' | 'prod';

export interface Environment {
  production: boolean;
  name: EnvironmentName;
  apiBaseUrl: string;
  appName: string;
}

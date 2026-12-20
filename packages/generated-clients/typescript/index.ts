// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: 72791eebf2de0af9

export type Platform = 'WINDOWS' | 'ANDROID' | 'WEB';

export type DeviceStatus = 'PENDING' | 'ACTIVE' | 'REVOKED' | 'LOST' | 'DELETED';

export type MediaType = 'IMAGE' | 'VIDEO' | 'DOCUMENT' | 'OTHER';

export type LifecycleState = 'DETECTED' | 'STABILITY_CHECK' | 'AWAITING_DECISION' | 'ACTIVE' | 'EXPIRING_SOON' | 'EXPIRED' | 'AWAITING_USER_REVIEW' | 'USER_CONFIRMED' | 'AWAITING_PLATFORM_APPROVAL' | 'TRASH_PENDING' | 'TRASHED' | 'RESTORED' | 'MISSING' | 'FAILED' | 'KEPT_FOREVER' | 'PERMANENTLY_DELETED' | 'DEVICE_REVOKED';

export type OperationType = 'TRASH' | 'RESTORE' | 'PERMANENT_DELETE' | 'VAULT_UPLOAD' | 'VAULT_DELETE';

export type OperationStatus = 'CREATED' | 'QUEUED' | 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED' | 'EXPIRED';

export type CommandStatus = 'CREATED' | 'DELIVERED' | 'ACKNOWLEDGED' | 'SUCCEEDED' | 'FAILED' | 'EXPIRED' | 'CANCELLED';

export type CleanupBatchStatus = 'OPEN' | 'PARTIALLY_CONFIRMED' | 'CONFIRMED' | 'COMPLETED' | 'DISMISSED';

export type SyncDirection = 'PUSH' | 'PULL';

export type ConfirmationToken = 'MOVE_TO_RECOVERABLE_TRASH';

export type JobStatus = 'READY' | 'LEASED' | 'SUCCEEDED' | 'RETRY_WAIT' | 'DEAD' | 'CANCELLED';

export type NotificationChannel = 'IN_APP' | 'WINDOWS_LOCAL' | 'ANDROID_LOCAL' | 'WEB_SSE' | 'DEVELOPMENT';

export type VaultStorageKind = 'LOCAL_MANAGED' | 'USER_DIRECTORY';

export const MEMENTO_API_OPERATIONS = [
  'getHealth',
  'getReadiness',
  'registerAccount',
  'verifyEmail',
  'createAuthSession',
  'logoutSession',
  'refreshAuthSession',
  'requestPasswordReset',
  'completePasswordReset',
  'establishRecentAuthentication',
  'listAuthSessions',
  'revokeAuthSession',
  'listDevices',
  'registerDevice',
  'updateDevice',
  'revokeDevice',
  'createDeviceCommand',
  'acknowledgeDeviceCommand',
  'getSettings',
  'updateSettings',
  'createExpirationRule',
  'updateExpirationRule',
  'deleteExpirationRule',
  'registerMediaItem',
  'getMediaItem',
  'updateMediaExpiration',
  'extendMediaExpiration',
  'keepMediaForever',
  'listCalendar',
  'getCalendarDate',
  'createCleanupBatch',
  'getCleanupBatch',
  'confirmCleanup',
  'skipCleanupItem',
  'restoreOperation',
  'permanentlyDeleteOperation',
  'pushSyncEvents',
  'pullSyncEvents',
  'createVaultUpload',
  'writeVaultCiphertext',
  'completeVaultUpload',
  'getVaultDownload',
  'listNotifications',
  'deleteVaultObject',
  'requestAccountExport',
  'requestAccountDeletion',
] as const;

export type MementoApiOperationId = (typeof MEMENTO_API_OPERATIONS)[number];

export interface MementoGeneratedClientConfig {
  readonly baseUrl: string;
}

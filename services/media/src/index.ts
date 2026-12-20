/**
 * @memento/media
 * Optional client-side encrypted media vault (DISABLED by default). Upload/download sessions, ciphertext metadata, integrity checks, quotas, and deletion orchestration.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 11 (BE-014).
 */
export interface MediaVaultServiceBoundary {
  readonly enabledByDefault: false;
  createUploadSession(input: unknown): Promise<never>;
  completeUpload(input: unknown): Promise<never>;
  createDownloadSession(userId: string, objectId: string): Promise<never>;
}

export const unimplementedMediaVaultService: MediaVaultServiceBoundary = {
  enabledByDefault: false,
  async createUploadSession() {
    throw new Error('VAULT_DISABLED: Optional encrypted media vault is disabled by default (Phase 11).');
  },
  async completeUpload() {
    throw new Error('VAULT_DISABLED: Optional encrypted media vault is disabled by default (Phase 11).');
  },
  async createDownloadSession() {
    throw new Error('VAULT_DISABLED: Optional encrypted media vault is disabled by default (Phase 11).');
  },
};
/**
 * @memento/devices
 * Device registration, capabilities, Ed25519 public keys, request-signature verification, command creation, expiry, revocation, and acknowledgement validation.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 4 (BE-003 / BE-008).
 */
export * from './protocol.js';
export * from './store.js';
export * from './commands.js';

export interface DeviceCommandServiceBoundary {
  createCommand(input: unknown): Promise<never>;
  acknowledge(input: unknown): Promise<never>;
  expireUndelivered(now: Date): Promise<never>;
}

export const unimplementedDeviceCommandService: DeviceCommandServiceBoundary = {
  async createCommand() {
    throw new Error('DEVICE_COMMANDS_NOT_IMPLEMENTED_PHASE_1: Command service belongs to Phase 4.');
  },
  async acknowledge() {
    throw new Error('DEVICE_COMMANDS_NOT_IMPLEMENTED_PHASE_1: Command acknowledgement belongs to Phase 4.');
  },
  async expireUndelivered() {
    throw new Error('DEVICE_COMMANDS_NOT_IMPLEMENTED_PHASE_1: Command expiry belongs to Phase 4.');
  },
};
export * from './android-cleanup.js';

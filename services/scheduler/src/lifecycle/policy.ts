import { isDecisionTimezone, type AbsoluteExpiration, type UtcInstant } from './time.js';

export interface LifecycleSnapshot {
  readonly state: string;
  readonly version: number;
  readonly expiresAt: UtcInstant | null;
  readonly isProtected: boolean;
  readonly keepForever?: boolean;
  readonly hasExecutableOperation?: boolean;
}

export type LifecycleDecision =
  | { readonly kind: 'SCHEDULE_ABSOLUTE' | 'EXTEND_ABSOLUTE' | 'RESCHEDULE' | 'RESUME_SCHEDULE'; readonly expiration: AbsoluteExpiration }
  | { readonly kind: 'KEEP_FOREVER' | 'KEEP_EXPIRED' | 'EVALUATE_DUE' }
  | { readonly kind: 'OPEN_REVIEW'; readonly hasOpenMembership: boolean };

type RejectionCode =
  | 'INVALID_VERSION'
  | 'STALE_VERSION'
  | 'INVALID_TRANSITION'
  | 'INVALID_ACTOR'
  | 'INVALID_DATE'
  | 'CLEANUP_CONFIRMED'
  | 'ALREADY_ELIGIBLE'
  | 'PROTECTED'
  | 'NO_EXPIRATION'
  | 'NOT_DUE'
  | 'DUPLICATE_REVIEW';

type ScheduleChange =
  | { readonly kind: 'replace'; readonly expiration: AbsoluteExpiration }
  | { readonly kind: 'clear' | 'retain' };

type Phase3Target = 'ACTIVE' | 'KEPT_FOREVER' | 'EXPIRED' | 'AWAITING_USER_REVIEW';

type DecisionResult =
  | { readonly accepted: false; readonly code: RejectionCode }
  | {
    readonly accepted: true;
    readonly event: {
      readonly decision: LifecycleDecision['kind'];
      readonly actor: string;
      readonly from: string;
      readonly to: Phase3Target;
      readonly expectedVersion: number;
      readonly version: number;
      readonly occurredAt: UtcInstant;
    };
    readonly schedule: ScheduleChange;
    readonly keepForever: boolean;
  };

interface Evaluation {
  readonly snapshot: LifecycleSnapshot;
  readonly decision: LifecycleDecision;
  /** Derived from authenticated authority by the caller, never a request field. */
  readonly actor: string;
  readonly expectedVersion: number;
  readonly now: UtcInstant;
}

const maxItemVersion = 2_147_483_647;
const warningWindowMicros = 86_400_000_000n;

export function deriveExpirationStatus(
  snapshot: Pick<LifecycleSnapshot, 'state' | 'expiresAt' | 'isProtected' | 'keepForever'>,
  now: UtcInstant,
): 'EXPIRING_SOON' | 'ELIGIBLE_FOR_CLEANUP' | null {
  const { state, expiresAt, isProtected, keepForever } = snapshot;
  if (isProtected || keepForever || expiresAt === null) return null;
  if (expiresAt <= now) {
    return ['ACTIVE', 'EXPIRED', 'AWAITING_USER_REVIEW'].includes(state) ? 'ELIGIBLE_FOR_CLEANUP' : null;
  }
  return state === 'ACTIVE' && expiresAt - now <= warningWindowMicros ? 'EXPIRING_SOON' : null;
}

function validVersion(version: number): boolean {
  return Number.isInteger(version) && version > 0 && version <= maxItemVersion;
}

function reject(code: RejectionCode): DecisionResult {
  return { accepted: false, code };
}

/**
 * Evaluates the Phase 3 edges in lifecycle.json. The caller must read the
 * item and review membership under transactional protection and append the
 * event with the write. A decision here confers no file-operation authority.
 */
export function evaluateLifecycleDecision(input: Evaluation): DecisionResult {
  const { snapshot, decision, actor, expectedVersion, now } = input;
  if (!validVersion(expectedVersion) || !validVersion(snapshot.version)) {
    return reject('INVALID_VERSION');
  }
  if (expectedVersion !== snapshot.version) return reject('STALE_VERSION');
  if (snapshot.version === maxItemVersion) return reject('INVALID_VERSION');

  function accept(to: Phase3Target, schedule: ScheduleChange): DecisionResult {
    return {
      accepted: true,
      event: {
        decision: decision.kind,
        actor,
        from: snapshot.state,
        to,
        expectedVersion,
        version: snapshot.version + 1,
        occurredAt: now,
      },
      schedule,
      keepForever: schedule.kind === 'clear' || (schedule.kind === 'retain' && snapshot.keepForever === true),
    };
  }

  switch (decision.kind) {
    case 'SCHEDULE_ABSOLUTE':
    case 'EXTEND_ABSOLUTE':
    case 'RESCHEDULE':
    case 'RESUME_SCHEDULE': {
      const [state, authority] = {
        SCHEDULE_ABSOLUTE: ['AWAITING_DECISION', 'user_or_rule'],
        EXTEND_ABSOLUTE: ['AWAITING_USER_REVIEW', 'user_extend'],
        RESCHEDULE: ['ACTIVE', 'user'],
        RESUME_SCHEDULE: ['KEPT_FOREVER', 'user'],
      }[decision.kind];
      if (snapshot.state !== state) return reject('INVALID_TRANSITION');
      if (actor !== authority) return reject('INVALID_ACTOR');
      if (snapshot.hasExecutableOperation) return reject('CLEANUP_CONFIRMED');
      if (decision.kind === 'EXTEND_ABSOLUTE' && snapshot.expiresAt === null) {
        return reject('INVALID_TRANSITION');
      }
      if (decision.kind === 'RESCHEDULE' && !snapshot.isProtected &&
          !snapshot.keepForever && snapshot.expiresAt !== null && snapshot.expiresAt <= now) {
        return reject('ALREADY_ELIGIBLE');
      }
      if (decision.expiration.expiresAt <= now || !isDecisionTimezone(decision.expiration.decisionTimezone)) {
        return reject('INVALID_DATE');
      }
      return accept('ACTIVE', { kind: 'replace', expiration: decision.expiration });
    }
    case 'KEEP_EXPIRED':
      if (snapshot.state !== 'EXPIRED') return reject('INVALID_TRANSITION');
      if (actor !== 'user') return reject('INVALID_ACTOR');
      if (snapshot.hasExecutableOperation) return reject('CLEANUP_CONFIRMED');
      return accept('ACTIVE', { kind: 'clear' });
    case 'KEEP_FOREVER':
      if (!['AWAITING_DECISION', 'ACTIVE', 'AWAITING_USER_REVIEW'].includes(snapshot.state)) {
        return reject('INVALID_TRANSITION');
      }
      if (actor !== 'user') return reject('INVALID_ACTOR');
      if (snapshot.hasExecutableOperation) return reject('CLEANUP_CONFIRMED');
      return accept('KEPT_FOREVER', { kind: 'clear' });
    case 'EVALUATE_DUE':
    case 'OPEN_REVIEW': {
      const openingReview = decision.kind === 'OPEN_REVIEW';
      if (snapshot.state !== (openingReview ? 'EXPIRED' : 'ACTIVE')) {
        return reject('INVALID_TRANSITION');
      }
      if (actor !== (openingReview ? 'review_service' : 'scheduler')) return reject('INVALID_ACTOR');
      if (snapshot.isProtected || snapshot.keepForever) return reject('PROTECTED');
      if (snapshot.expiresAt === null) return reject('NO_EXPIRATION');
      if (snapshot.expiresAt > now) return reject('NOT_DUE');
      if (openingReview && decision.hasOpenMembership !== false) return reject('DUPLICATE_REVIEW');
      return accept(openingReview ? 'AWAITING_USER_REVIEW' : 'EXPIRED', { kind: 'retain' });
    }
    default:
      return reject('INVALID_TRANSITION');
  }
}

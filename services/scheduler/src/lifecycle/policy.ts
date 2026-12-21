import { isDecisionTimezone, type AbsoluteExpiration, type UtcInstant } from './time.js';

export interface LifecycleSnapshot {
  readonly state: string;
  readonly version: number;
  readonly expiresAt: UtcInstant | null;
  readonly isProtected: boolean;
}

export type LifecycleDecision =
  | { readonly kind: 'SCHEDULE_ABSOLUTE' | 'EXTEND_ABSOLUTE'; readonly expiration: AbsoluteExpiration }
  | { readonly kind: 'KEEP_FOREVER' | 'EVALUATE_DUE' }
  | { readonly kind: 'OPEN_REVIEW'; readonly hasOpenMembership: boolean };

type RejectionCode =
  | 'INVALID_VERSION'
  | 'STALE_VERSION'
  | 'INVALID_TRANSITION'
  | 'INVALID_ACTOR'
  | 'INVALID_DATE'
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
    };
  }

  switch (decision.kind) {
    case 'SCHEDULE_ABSOLUTE':
    case 'EXTEND_ABSOLUTE': {
      const isExtension = decision.kind === 'EXTEND_ABSOLUTE';
      if (snapshot.state !== (isExtension ? 'AWAITING_USER_REVIEW' : 'AWAITING_DECISION')) {
        return reject('INVALID_TRANSITION');
      }
      if (actor !== (isExtension ? 'user_extend' : 'user_or_rule')) return reject('INVALID_ACTOR');
      // The supported extension starts from an existing due review.
      if (isExtension && (snapshot.expiresAt === null || snapshot.expiresAt > now)) {
        return reject('INVALID_TRANSITION');
      }
      if (decision.expiration.expiresAt <= now || !isDecisionTimezone(decision.expiration.decisionTimezone)) {
        return reject('INVALID_DATE');
      }
      return accept('ACTIVE', { kind: 'replace', expiration: decision.expiration });
    }
    case 'KEEP_FOREVER':
      if (!['AWAITING_DECISION', 'ACTIVE', 'AWAITING_USER_REVIEW'].includes(snapshot.state)) {
        return reject('INVALID_TRANSITION');
      }
      if (actor !== 'user') return reject('INVALID_ACTOR');
      return accept('KEPT_FOREVER', { kind: 'clear' });
    case 'EVALUATE_DUE':
    case 'OPEN_REVIEW': {
      const openingReview = decision.kind === 'OPEN_REVIEW';
      if (snapshot.state !== (openingReview ? 'EXPIRED' : 'ACTIVE')) {
        return reject('INVALID_TRANSITION');
      }
      if (actor !== (openingReview ? 'review_service' : 'scheduler')) return reject('INVALID_ACTOR');
      if (snapshot.isProtected) return reject('PROTECTED');
      if (snapshot.expiresAt === null) return reject('NO_EXPIRATION');
      if (snapshot.expiresAt > now) return reject('NOT_DUE');
      if (openingReview && decision.hasOpenMembership !== false) return reject('DUPLICATE_REVIEW');
      return accept(openingReview ? 'AWAITING_USER_REVIEW' : 'EXPIRED', { kind: 'retain' });
    }
    default:
      return reject('INVALID_TRANSITION');
  }
}

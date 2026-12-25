/**
 * Frozen insight-api error messages mapped to locale keys. Backend message
 * strings are frozen API values: match them verbatim, never rewrite them.
 * Unmapped messages fall back to the raw backend text.
 */
export const API_ERROR_MESSAGE_KEYS: Readonly<Record<string, string>> = {
  'business month has no published data version':
    'apiErrors.noPublishedVersion',
  'perspective is not implemented in this phase':
    'apiErrors.perspectiveNotImplemented',
  'no known section selected': 'apiErrors.noKnownSection',
  'report not found': 'apiErrors.reportNotFound',
  'unknown perspective': 'apiErrors.unknownPerspective',
  'drill month after report month': 'apiErrors.drillMonthAfterReport',
  'tenant and business month are required': 'apiErrors.tenantMonthRequired',
  'invalid business month': 'apiErrors.invalidBusinessMonth',
  'ledger release not found': 'apiErrors.ledgerReleaseNotFound',
};

'use strict';

function currentSession(store) {
  const snap = store.snapshot();
  const accountKey = snap.authenticated && (snap.data?.passenger?.id || snap.data?.passengerId);
  return { accountKey: accountKey || null, epoch: snap.sessionEpoch, authenticated: snap.authenticated };
}

function sameSession(first, second) {
  return !!first && !!second && first.epoch === second.epoch && first.accountKey === second.accountKey &&
    first.authenticated === second.authenticated;
}

module.exports = { currentSession, sameSession };

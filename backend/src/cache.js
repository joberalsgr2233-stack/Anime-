// Shared in-memory response cache. Admin writes clear it so changes show up immediately.
const hooks = [];
module.exports = {
  memo: new Map(),
  onClear(fn) { hooks.push(fn); },
  clear() { this.memo.clear(); hooks.forEach((f) => f()); },
};

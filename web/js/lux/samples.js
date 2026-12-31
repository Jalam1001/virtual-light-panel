// Port of org.pocketlab.measure.SampleBuffer: fixed-memory graph history.
// When full, every second point is dropped and the keep-rate halves.
export class SampleBuffer {
  constructor(capacity = 2048) {
    if (capacity < 4 || capacity % 2) throw new Error("capacity");
    this.t = new Float64Array(capacity); this.v = new Float32Array(capacity);
    this.b = new Uint8Array(capacity); this.clear();
  }
  clear() { this.n = 0; this.stride = 1; this.skip = 0; this.pendingBreak = false; }
  add(seconds, value) {
    if (this.skip !== 0 && !this.pendingBreak) { this.skip = (this.skip + 1) % this.stride; return; }
    if (this.n === this.t.length) this.compact();
    const n = this.n;
    this.t[n] = seconds; this.v[n] = value;
    this.b[n] = this.pendingBreak && n > 0 ? 1 : 0;
    this.pendingBreak = false; this.n++;
    this.skip = this.stride === 1 ? 0 : 1;
  }
  markBreak() { this.pendingBreak = true; }
  compact() {
    let m = 0, carry = false;
    for (let i = 0; i < this.n; i++) {
      if ((i & 1) === 0) {
        this.t[m] = this.t[i]; this.v[m] = this.v[i];
        this.b[m] = (this.b[i] || carry) && m > 0 ? 1 : 0; carry = false; m++;
      } else carry = carry || this.b[i] === 1;
    }
    if (carry) this.pendingBreak = true;
    this.n = m; this.stride *= 2;
  }
  size() { return this.n; }
  time(i) { return this.t[i]; }
  value(i) { return this.v[i]; }
  breakBefore(i) { return this.b[i] === 1; }
}

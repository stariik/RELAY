export interface DiffLine {
  t: 'same' | 'add' | 'del'
  text: string
}

/** Classic LCS line diff — plenty for payload JSON and sink action lines. */
export function diffLines(a: string, b: string): DiffLine[] {
  const A = a.split('\n')
  const B = b.split('\n')
  const n = A.length
  const m = B.length
  const lcs: number[][] = Array.from({ length: n + 1 }, () => new Array<number>(m + 1).fill(0))
  for (let i = n - 1; i >= 0; i--) {
    for (let j = m - 1; j >= 0; j--) {
      lcs[i][j] = A[i] === B[j] ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1])
    }
  }
  const out: DiffLine[] = []
  let i = 0
  let j = 0
  while (i < n && j < m) {
    if (A[i] === B[j]) {
      out.push({ t: 'same', text: A[i] })
      i++
      j++
    } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
      out.push({ t: 'del', text: A[i] })
      i++
    } else {
      out.push({ t: 'add', text: B[j] })
      j++
    }
  }
  while (i < n) out.push({ t: 'del', text: A[i++] })
  while (j < m) out.push({ t: 'add', text: B[j++] })
  return out
}

export function hasChanges(diff: DiffLine[]): boolean {
  return diff.some((d) => d.t !== 'same')
}

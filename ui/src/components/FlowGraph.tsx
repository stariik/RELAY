import { useCallback, useEffect, useRef, useState } from 'react'
import { useStream } from '../stream'
import type { NodeDef, NodeStat, PipelineView, StreamMsg } from '../types'

/**
 * Hand-rolled SVG flow graph: source → steps → sinks laid out left to right,
 * orthogonal blueprint-style connectors, live counters and health colors per
 * node, and dots that travel the edges as real events transit them.
 */

const NW = 156
const NH = 58
const GAPX = 56
const PAD = 18
const SINK_GAP = 16

interface LaidNode {
  def: NodeDef
  kind: 'source' | 'step' | 'sink'
  x: number
  y: number
}

interface Dot {
  key: number
  edge: string
}

let dotSeq = 0

export function FlowGraph({
  pipeline,
  stats,
}: {
  pipeline: PipelineView
  stats?: Record<string, NodeStat>
}) {
  const { nodes, edges, width, height } = layout(pipeline)
  const pathRefs = useRef(new Map<string, SVGPathElement>())
  const [dots, setDots] = useState<Dot[]>([])

  useStream(
    useCallback(
      (m: StreamMsg) => {
        if (m.type !== 'transit' || m.pipeline !== pipeline.id) return
        const edge = `${m.from}->${m.to}`
        setDots((d) => (d.length > 40 ? d : [...d, { key: dotSeq++, edge }]))
      },
      [pipeline.id],
    ),
  )

  const removeDot = useCallback((key: number) => {
    setDots((d) => d.filter((x) => x.key !== key))
  }, [])

  return (
    <div className="flow-scroll">
      <svg className="flow-graph" width={width} height={height} viewBox={`0 0 ${width} ${height}`}>
        <defs>
          <marker id={`arrow-${pipeline.id}`} viewBox="0 0 8 8" refX="7" refY="4" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
            <path d="M 0 0.8 L 7.2 4 L 0 7.2 z" className="edge-arrow" />
          </marker>
        </defs>
        {edges.map((e) => (
          <path
            key={e.key}
            d={e.d}
            className="edge-line"
            markerEnd={`url(#arrow-${pipeline.id})`}
            ref={(el) => {
              if (el) pathRefs.current.set(e.key, el)
              else pathRefs.current.delete(e.key)
            }}
          />
        ))}
        {dots.map((dot) => {
          const path = pathRefs.current.get(dot.edge)
          return path ? (
            <TransitDot key={dot.key} path={path} onDone={() => removeDot(dot.key)} />
          ) : null
        })}
        {nodes.map((n) => (
          <NodeBox key={n.def.id} node={n} stat={stats?.[n.def.id]} />
        ))}
      </svg>
    </div>
  )
}

function layout(p: PipelineView) {
  const sinkCount = Math.max(1, p.sinks.length)
  const contentH = Math.max(NH, sinkCount * (NH + SINK_GAP) - SINK_GAP)
  const midY = PAD + contentH / 2
  const colX = (col: number) => PAD + col * (NW + GAPX)

  const nodes: LaidNode[] = []
  nodes.push({ def: p.source, kind: 'source', x: colX(0), y: midY - NH / 2 })
  p.steps.forEach((s, i) => {
    nodes.push({ def: s, kind: 'step', x: colX(i + 1), y: midY - NH / 2 })
  })
  const sinkCol = p.steps.length + 1
  const sinksTop = PAD + (contentH - (p.sinks.length * (NH + SINK_GAP) - SINK_GAP)) / 2
  p.sinks.forEach((s, j) => {
    nodes.push({ def: s, kind: 'sink', x: colX(sinkCol), y: sinksTop + j * (NH + SINK_GAP) })
  })

  const edges: { key: string; d: string }[] = []
  const chain = ['source', ...p.steps.map((s) => s.id)]
  for (let i = 0; i < chain.length - 1; i++) {
    const x1 = colX(i) + NW
    const x2 = colX(i + 1)
    edges.push({ key: `${chain[i]}->${chain[i + 1]}`, d: `M ${x1} ${midY} L ${x2 - 2} ${midY}` })
  }
  const lastStep = chain[chain.length - 1]
  const fanX1 = colX(chain.length - 1) + NW
  const fanXm = fanX1 + GAPX / 2
  p.sinks.forEach((s, j) => {
    const sy = sinksTop + j * (NH + SINK_GAP) + NH / 2
    const x2 = colX(sinkCol)
    const d =
      Math.abs(sy - midY) < 1
        ? `M ${fanX1} ${midY} L ${x2 - 2} ${midY}`
        : `M ${fanX1} ${midY} L ${fanXm} ${midY} L ${fanXm} ${sy} L ${x2 - 2} ${sy}`
    edges.push({ key: `${lastStep}->${s.id}`, d })
  })

  return {
    nodes,
    edges,
    width: colX(sinkCol) + NW + PAD,
    height: contentH + PAD * 2,
  }
}

function NodeBox({ node, stat }: { node: LaidNode; stat?: NodeStat }) {
  const health = stat?.health ?? 'idle'
  const label =
    node.kind === 'source'
      ? node.def.type
      : node.def.type + (node.def.type === 'branch' ? ` ⑂${(node.def.config.cases as unknown[])?.length ?? ''}` : '')
  return (
    <g className={`flow-node ${node.kind} health-${health}`} transform={`translate(${node.x}, ${node.y})`}>
      <rect className="node-rect" width={NW} height={NH} rx={2} />
      <text className="node-type" x={9} y={16}>
        {node.kind === 'source' ? 'SOURCE' : node.kind.toUpperCase()} · {label}
      </text>
      <text className="node-id" x={9} y={33}>
        {node.def.id}
      </text>
      <text className="node-counts" x={9} y={49}>
        {stat ? `✓${stat.ok}${stat.filtered ? `  ⊘${stat.filtered}` : ''}${stat.retry ? `  ↻${stat.retry}` : ''}${stat.error ? `  ✕${stat.error}` : ''}` : '—'}
      </text>
      <circle className="node-health" cx={NW - 11} cy={11} r={4} />
      {stat && stat.ratePerMin > 0 && (
        <text className="node-rate" x={NW - 22} y={15} textAnchor="end">
          {stat.ratePerMin}/m
        </text>
      )}
    </g>
  )
}

function TransitDot({ path, onDone }: { path: SVGPathElement; onDone: () => void }) {
  const ref = useRef<SVGCircleElement>(null)
  const onDoneRef = useRef(onDone)
  onDoneRef.current = onDone

  useEffect(() => {
    const len = path.getTotalLength()
    const start = performance.now()
    const DURATION = 550
    let raf = 0
    const tick = (now: number) => {
      const t = Math.min(1, (now - start) / DURATION)
      const pt = path.getPointAtLength(len * t)
      if (ref.current) {
        ref.current.setAttribute('cx', String(pt.x))
        ref.current.setAttribute('cy', String(pt.y))
      }
      if (t < 1) {
        raf = requestAnimationFrame(tick)
      } else {
        onDoneRef.current()
      }
    }
    raf = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(raf)
  }, [path])

  return <circle ref={ref} className="transit-dot" r={3.5} cx={-10} cy={-10} />
}

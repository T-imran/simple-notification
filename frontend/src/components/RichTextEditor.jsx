import { useEffect, useRef } from 'react'
import Quill from 'quill'
import 'quill/dist/quill.snow.css'

const TOOLBAR = [
  [{ header: [1, 2, 3, false] }],
  ['bold', 'italic', 'underline', 'strike'],
  [{ color: [] }, { background: [] }],
  [{ list: 'ordered' }, { list: 'bullet' }],
  [{ align: [] }],
  ['blockquote', 'code-block'],
  ['link'],
  ['clean'],
]

export default function RichTextEditor({ value, onChange, placeholder }) {
  const containerRef = useRef(null)
  const quillRef    = useRef(null)
  const onChangeRef = useRef(onChange)

  // keep the callback ref fresh without re-creating quill
  useEffect(() => { onChangeRef.current = onChange }, [onChange])

  useEffect(() => {
    if (quillRef.current) return // already initialized

    quillRef.current = new Quill(containerRef.current, {
      theme: 'snow',
      placeholder: placeholder || 'Write your email body here…',
      modules: { toolbar: TOOLBAR },
    })

    quillRef.current.on('text-change', () => {
      const html = quillRef.current.getSemanticHTML()
      onChangeRef.current(html === '<p></p>' ? '' : html)
    })
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  // sync external value → editor (only when value changes from outside)
  const prevValue = useRef(value)
  useEffect(() => {
    const q = quillRef.current
    if (!q) return
    // avoid feedback loop: skip if value matches what quill just emitted
    const current = q.getSemanticHTML()
    const normalised = current === '<p></p>' ? '' : current
    if (value !== prevValue.current && value !== normalised) {
      q.clipboard.dangerouslyPasteHTML(value || '')
    }
    prevValue.current = value
  }, [value])

  return (
    <div style={{ border: '1px solid #d1d5db', borderRadius: 8, overflow: 'hidden', marginBottom: 16 }}>
      <div ref={containerRef} style={{ minHeight: 200 }} />
    </div>
  )
}

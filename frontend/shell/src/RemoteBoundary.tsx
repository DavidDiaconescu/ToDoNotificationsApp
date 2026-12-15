import { Component, type ReactNode } from 'react'

type Props = { name: string; children: ReactNode }
type State = { failed: boolean }

/** Keeps the shell usable when one remote micro-frontend cannot be loaded. */
export default class RemoteBoundary extends Component<Props, State> {
  state: State = { failed: false }

  static getDerivedStateFromError(): State {
    return { failed: true }
  }

  render() {
    return this.state.failed
      ? <div className="card error" role="alert">{this.props.name} is currently unavailable.</div>
      : this.props.children
  }
}

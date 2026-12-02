import { mkdirSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

export default class EvidenceReporter {
  tests = []

  onTestEnd(test, result) {
    const failedPhase = result.steps.find(
      (step) => step.category === 'test.step' && step.error
    )?.title
    this.tests.push({
      title: test.title,
      status: result.status,
      durationMs: result.duration,
      failedPhase,
    })
    process.stdout.write(
      `${result.status} ${test.title}${failedPhase ? ` at ${failedPhase}` : ''}\n`
    )
  }

  onEnd(result) {
    const directory = process.env.ACCEPTANCE_EVIDENCE_DIR
    mkdirSync(directory, { recursive: true })
    writeFileSync(
      join(
        directory,
        `playwright-${process.env.ACCEPTANCE_MODE === 'production' ? 'production' : 'demo'}.json`
      ),
      JSON.stringify({ status: result.status, tests: this.tests }, null, 2) +
        '\n'
    )
  }

  printsToStdio() {
    return true
  }
}

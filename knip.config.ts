import type { KnipConfig } from 'knip'

const config: KnipConfig = {
  entry: [
    'e2e/capture.mjs',
    'e2e/evidence-reporter.mjs',
    'scripts/openapi.mjs',
  ],
  ignore: [
    'src/components/ui/**',
    'src/components/layout/app-title.tsx',
    'src/tanstack-table.d.ts',
  ],
}

export default config

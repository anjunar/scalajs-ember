import { spawn } from 'node:child_process'
import { fileURLToPath } from 'node:url'

// With EMBER_TIMING_AWAKE set to an affinity mask (hexadecimal, as `start /affinity` takes it), the
// timing run keeps that processor busy while it lasts (keep-awake.mjs, timing/README.md). Windows
// only, as the reference machine is.
export default async function awake() {
  const mask = process.env.EMBER_TIMING_AWAKE
  if (!mask) return undefined
  if (!/^[0-9A-Fa-f]+$/.test(mask)) throw new Error(`EMBER_TIMING_AWAKE is no affinity mask: ${mask}`)
  const script = fileURLToPath(new URL('./keep-awake.mjs', import.meta.url))
  const line = `start "" /b /wait /affinity ${mask} "${process.execPath}" "${script}" ${process.pid}`
  const child = spawn('cmd.exe', ['/d', '/s', '/c', `"${line}"`], {
    stdio: 'ignore',
    windowsHide: true,
    windowsVerbatimArguments: true,
  })
  // The busy process ends with this one; the shell that started it goes now.
  return () => child.kill()
}

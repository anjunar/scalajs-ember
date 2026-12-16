// Keeps one processor busy for as long as the process named by its argument lives (timing/README.md).
//
// Typing is a light load in bursts: a few milliseconds of work for each key, then nothing. Under a
// balanced power plan the processor saves power between the bursts and comes back slowly, and a key
// then takes up to twice as long in Firefox as the same work with the processor awake (WL5.6,
// F-WL5P-4). One busy processor, an efficiency core away from the browser's, keeps it awake.
const watched = Number(process.argv[2])
for (;;) {
  const until = Date.now() + 250
  while (Date.now() < until) {
    // busy on purpose
  }
  try {
    process.kill(watched, 0)
  } catch {
    process.exit(0)
  }
}

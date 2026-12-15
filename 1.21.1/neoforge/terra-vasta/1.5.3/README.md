# Terra Vasta 1.5.3 (Minecraft 1.21.1, NeoForge)

Fixes terrain not appearing after flying or falling into new areas (you saw only the far-terrain shapes until you rejoined).

- Cause: when you moved into a chunk that was still generating, the server stopped and waited for it to finish. NeoForge loads the chunk you move into, and collision checks also waited for it. A tall Terra Vasta chunk takes much longer to generate than a vanilla one, so the whole server froze for up to 35 seconds. Nothing was ticked or sent to the client while it was frozen.
- In Terra Vasta worlds the server no longer waits. The chunk arrives when it is ready.
- The client applies incoming chunk lighting several milliseconds per frame instead of a tenth of the queue, so new chunks are drawn sooner.
- Generation is cheaper: ore layers repeat 4 times below the surface (down to about 1,500 blocks), and chunk lookups during feature placement are cached.

Test (fast flight, then stop): before, the server had 12 of the 49 nearby chunks done 11 s after stopping and the client showed none. Now all 49 are generated, sent, lit and drawn.

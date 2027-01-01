# Bitácora de traspaso entre sesiones de Claude

**Claude 1:** la sesión de la otra cuenta. **Claude 2:** el chat que sigue mientras tanto.

Antes de seguir: haz `git pull` y revisa esta bitácora contra `git log`.

## 2026-12-31, Claude 2

**Revisado**
- Cloné el repo. Último commit visto: `345a288`.
- Leí el README, el workflow, `SelfTest.java` y el resumen de los últimos commits.

**Cambios en el código**
- Ninguno.

**Estado**
- La compilación de `345a288` falló. No vi los logs, así que la causa es desconocida.
- No puedo compilar ni subir cambios desde el chat.
- El README marca menú, reglas e IA como pendientes, aunque hay código para ellos.

**Pendiente**
- El usuario quiere pedir arreglos específicos; todavía no dice cuáles.

## Formato para cada arreglo

- Fecha:
- Pedido del usuario:
- Archivos cambiados:
- Qué se cambió y por qué:
- Resultado de la compilación (✅ / ❌ / sin verificar):
- Qué debería revisar Claude 1:

## 2026-12-31, Claude4
- Pedido: arreglar el bloque repelente (solo eso; el resto de la lista de errores no lo toqué).
- Cambios (`Repellents.java`, commit 99836b9, versión sigue en 0.11.0): los salvajes dentro del radio huyen; shiny, ultra-rare o superior, legendarios, míticos y ultraentes no se bloquean ni huyen.
- Compilación: ✅ en Actions. Sin probar en juego (lo prueba el usuario).
- Dato: código de Cobblemon 1.8.4 consultable en github.com/playverse-studio/cobblemon (tag `1.8.4`). El token no permite editar workflows.

## 2026-12-31, Claude 2 (encargado solo de las raids)

- VS vacío: el boss usa `RaidActor` (ligado al NPC) para que su Pokémon salga al mundo. Causa probable, sin verificar en el juego.
- Tamaño: el NPC raid se ve normal; el boss crece al entrar en combate (`Raids.grow`).
- Objeto oculto: quitado del modelo visible y `setHeldItemVisible(false)` por reflexión en el boss (nombre del método sin verificar; si falla, deja un aviso en el log).
- Bossbar eliminada.
- No toqué el crasheo al ganar ni el resto de la lista.

## 2026-12-31, Claude1 (entrenadores NPC, crasheos y logros)

- Crasheo al ganar: según el log del usuario, un script Molang externo en la victoria trata al actor como NPC nativo (`t.loser.npc` no existe). `BattleVictoryEventMixin` vacía las listas de NPCs en combates con `TrainerActor` (cubre `RaidActor`, que lo extiende).
- Drops al debilitarse: `DropGuard` marca los Pokémon de todo combate sin salvajes (NPC, raid, PvP) y `PokemonDropsMixin` cancela `doDeathDrops`.
- Logros (NPC y Pokédex): ocultos hasta completarse.
- Versión sin cambios (0.11.0), a pedido del usuario.
- Compilación: ✅. Sin probar en juego.
- No toqué raids, repelente ni `/pokegivepaste` (este último sigue fallando al indicar jugador).

## 2026-12-31, Claude3 (encargado solo de la IA de combate)

- Pedido: mejorar la IA de combate de los NPC (entrenadores y raids).
- Archivos (solo `ai/`): `TrainerAI.java` (reescrito, ahora solo conecta con Cobblemon), nuevos `Brain.java` (decisiones), `Calc.java` (daño y velocidad), `BattleState.java` (lee el protocolo de Showdown) y `Mon.java`.
- Error corregido: `BattlePokemon.statChanges` nunca se rellena en Cobblemon, así que la IA anterior no veía subidas ni bajadas de stats.
- La IA lee ataques, habilidad, objeto y stats del rival (no sabe qué botón apretó ese turno) y calcula daños.
- Orden: rematar → Encore/Yawn → sobrevivir → dormir/quemar → frenar seteo, clima o terreno → Soak → setear → curar/stall → hazards → cambiar → pegar.
- Reglas: no repite Protect, Wish ni Substitute; Fake Out solo al entrar; no quema atacantes especiales; máximo 2 cambios voluntarios seguidos; con +2 se queda a pegar.
- Limitaciones: daño aproximado (sin críticos; potencias variables por peso y similares fijas en 80); en dobles ya no usa Follow Me/Rage Powder con intención; solo megaevolución como gimmick.
- Versión sin cambios (0.11.0). Sin tests ni simulaciones, a pedido del usuario: lo prueba en juego.

## 2026-12-31, Claude3 (IA: ataques sin efecto)

- Pedido: un NPC usó un ataque eléctrico contra un tipo Tierra.
- Cambios (`ai/`): el último recurso ya no elige ataques sin efecto (usa apoyo, cambia o protege); Nuzzle y Thunder Wave respetan inmunidades; se lee la teracristalización.
- Sin probar en juego.

## 2026-12-31, Claude3 (raid: objeto del boss)

- Pedido: el boss de raid seguía soltando su objeto equipado al morir.
- Cambios (`battle/Raids.java`, zona de Claude2): al llegar a 0 PS se le quita el objeto al Pokémon del boss (es un clon) y se vacía el equipamiento de la entidad. `DropGuard` queda igual.
- Causa exacta sin confirmar. Sin probar en juego.

## 2026-12-31, Claude1 (/pokegivepaste)

- `/pokegivepaste <jugador> <link>` fallaba porque la rama de texto libre se quedaba con todo; ahora la rama con jugador se registra primero (`GivePasteCommand.java`). Versión sin cambios. Sin probar en juego.

## 2026-12-31, Claude3 (raids: entrada grupal, vetos y ajustes; zona de Claude2)

- Pedido: un clic mete a todos en radio 15; vetar movimientos que rompen la raid; veneno fijo 3%; +20% vida y velocidad; tamaño x4 y +10% por jugador.
- `Raids.java`: `join` mete a los jugadores a 15 bloques del NPC (esfera); crece 10% por jugador adicional; vida x1.2.
- `RaidEngine.java`: vetados (fallan) Super Fang, Ruination, Nature's Madness, Endeavor, Pain Split, OHKO, Encore, Disable, Torment, Destiny Bond, Perish Song, Trick y Switcheroo. Veneno y tóxico quitan 3% fijo del total; otro daño que no sea de ataque, máximo 3%. Velocidad x1.2.
- `TrainerConfig.java`: tamaño por defecto 4 (los guardados con 3 pasan a 4). `ai/TrainerAI.java` considera la velocidad extra.
- Sin probar en juego.

## 2026-12-31, Claude1 (drops en combate)

- Seguían cayendo objetos porque `DropGuard` usaba `BATTLE_STARTED_PRE`, y Cobblemon no lo publica con `canPreempt = false` (como arrancamos nuestros combates). Se eliminó `DropGuard`; `PokemonDropsMixin` ahora usa `pokemon.isBattleClone()`. Versión sin cambios. Sin probar en juego.

## 2026-12-31, Claude 2 (raids: duplicado, bloqueo y empujón)

- Con algún combate activo nadie más puede entrar (`Raids.join`).
- Duplicado: causa no confirmada. Ahora solo un boss de la raid es visible y cada copia se elimina al terminar su combate.
- Empujón radial de ~6 bloques a quienes entran. Sin probar en juego.

## 2026-12-31, Claude 2 (desconexión al megaevolucionar)

- `TeamPacketMixin`: reintenta codificar `cobblemon:battle_update_team` si los datos cambian a mitad del envío. Nuestro código no usa esos datos; causa exacta sin confirmar. Sin probar en juego.

## 2026-12-31, Claude 2 (empujón y efecto de inicio)

- Empujón también contra NPC (~6 bloques, `Battles.push`); en raids ~9 bloques.
- Raids: rugido, explosión y anillo de fuego al empezar. Sin probar en juego.

- Inicio de raid: el rugido se cambió por explosión grave y trueno lento (Claude2).

- Versión 0.12.0; el jar y el nombre visible pasan a ser KEKEMON, el id no cambia (Claude2).

## 2026-12-31, Claude 2 (versión)

- El mod se muestra como KEKEMON, versión 0.12.0; el jar es `kekemon-0.12.0.jar`. El id `kekemon_trainers` no cambia.

## 2026-12-31, Claude 2 (modelo duplicado en raid)

- El usuario sigue viendo varios modelos del boss. Las copias sobrantes ahora quedan con escala 0.01 además de invisibles. Sin probar en juego. La batalla sigue siendo una por jugador con vida compartida.

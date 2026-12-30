# KEKEMON Trainers

Mod propio de NPCs entrenadores para Fabric 1.21.1 + Cobblemon.

## Estado
- [x] Lector de Pokepaste / Showdown (Java puro, probado)
- [x] Proyecto Fabric compilando con GitHub Actions
- [x] Catálogo de formas leído desde Cobblemon
- [x] NPC + huevo generador + cubo (mover / eliminar / configurar; Shift cambia de modo)
- [ ] Menú: nombre, skin (URL o archivo), equipo, diálogos (privados o públicos)
- [ ] Reglas: nivel 50, orden o aleatorio, individual o dobles, límite de victorias, recompensas
- [ ] IA de combate con seteo y cambios

## Probar el lector
    javac -encoding UTF-8 -d out src/main/java/cl/kekemon/trainers/paste/*.java src/test/java/PasteParserTest.java && java -cp out PasteParserTest

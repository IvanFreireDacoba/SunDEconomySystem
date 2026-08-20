# SunDEconomySystem

Mod **server-side** para Fabric 1.20.1 que gobierna la economía del
servidor SunD Origins sobre [Numismatic
Overhaul](https://modrinth.com/mod/numismatic-overhaul): no reimplementa
monedas, purse ni money bags, **lee y escribe sobre su API real**
(`CurrencyComponent`, `CurrencyHelper`, `MoneyBagItem`...) y expone/
sincroniza el resultado como un scoreboard (`sundeco_p:sunbit`) para que
[SunDScoreSync](https://github.com/IvanFreireDacoba/SunDScoreSync) lo
lleve a MySQL — ese scoreboard es la fuente de verdad que ve la web.

No requiere nada en el cliente (`"environment": "server"` en
`fabric.mod.json`) — solo se instala en el servidor.

## Moneda

**SunBit** (singular `SunBit`, plural `SunBits`), economía principal
`sundeco_p:sunbit`. El objective guarda un único entero — el saldo total
real del jugador, `purse + monedas sueltas + money bags`, no tres
contadores por denominación. El desglose singular/plural es solo texto
de UI, nunca un segundo scoreboard.

## Saldo real de un jugador

Siempre la suma de tres sitios, todos vía la API real de Numismatic
Overhaul (nunca leídos/escritos a mano):

1. **Purse** — `CurrencyComponent` (Cardinal Components), un único
   `long`, es el saldo "abstracto" del HUD.
2. **Monedas sueltas** — stacks de `bronze_coin`/`silver_coin`/
   `gold_coin` en el inventario.
3. **Money bags** — stacks de `money_bag`, valor propio en NBT.

## Sincronización purse/inventario ↔ scoreboard

`sundeco_p:sunbit` debe ser en todo momento igual al saldo real, en las
dos direcciones:

- **Cambio originado en el juego** (pagar, cobrar, `/pay`, comprar en una
  tienda, trading con aldeanos, loot, drops de mobs...): se actualiza el
  scoreboard al nuevo total real en el mismo tick.
- **Cambio originado fuera del juego** (la web modifica
  `sundeco_p:sunbit` directamente en MySQL y SunDScoreSync lo baja al
  servidor — p.ej. una compra hecha con moneda ingame desde la web): se
  detecta comparando contra un objective "sombra" interno
  (`sundeco_p:sunbit__lastsync`, nunca se muestra) que guarda el último
  valor que este mod escribió — si no coincide con el scoreboard real,
  hubo un cambio externo. Si el scoreboard bajó, se cobra la diferencia
  en cascada (purse → monedas sueltas → money bags); si subió, se abona
  al purse sin generar monedas físicas. Si el cobro no llega a cubrirse
  ni sumando las tres ubicaciones, se revierte el scoreboard al total
  real disponible y se avisa en el log del servidor — nunca se deja un
  saldo negativo en silencio.

Esta reconciliación corre al hacer login (cubre todo lo que pasó
offline) y en un poll periódico cada 10 segundos mientras el jugador
está online (cubre trading/loot/drops en tiempo real, que Numismatic
Overhaul puede generar sin pasar por este mod).

**Jugador sin scoreboard todavía** (nuevo de verdad, o el mod se instaló
después de que ya existiera en el servidor): se detecta explícitamente
(`Scoreboard#hasPlayerScore`, no por casualidad) y se inicializa
`sundeco_p:sunbit` directamente al saldo real que tenga en ese momento,
sin pasar por la lógica de diff (no hay "último valor conocido" con el
que comparar todavía).

## Cobro en cascada

`cobrar(jugador, precio)` — 3 niveles estrictos, cada uno solo se toca
si el anterior no alcanzó (nunca se usa
`CurrencyHelper.deductFromInventory` tal cual, mezclaría monedas sueltas
y money bags sin este orden):

1. **Purse.**
2. **Monedas sueltas** del inventario (nunca money bags), de mayor a
   menor denominación.
3. **Money bags** — si una sola bolsa combinada alcanza para cubrir el
   resto, se reescribe su desglose en vez de destruirla (da cambio en la
   propia bolsa); si hace falta vaciar varias, se consumen enteras y el
   sobrante se devuelve como monedas sueltas.

Si tras los tres niveles no se cubre el precio, la transacción se
aborta entera (el purse usa su propio sistema de transacciones
`pushTransaction`/`popTransaction` para no quedar a medio cobrar).

## Comandos

### `/pay <jugador> <cantidad>` (alias `/pagar`)

Sin permiso de operador — cualquier jugador puede pagar a otro. Cobra al
emisor con la cascada de arriba, abona al receptor directamente al
purse (nunca genera monedas físicas). Mismo comando, dos nombres (`pay`
en inglés por costumbre de otros mods de economía, `pagar` para que
encaje con el resto de comandos en español).

### `/dinero`

Sin permiso de operador. El jugador consulta su propio saldo real
(`NumismaticBridge.totalBalance`, la misma fuente que usa el scoreboard
`sundeco_p:sunbit`) — no acepta jugador objetivo, solo el tuyo propio.

### `/SunDEcoSystem` (requiere operador, nivel 2)

Sistema de tiendas **sin bloque ni entidad en el mundo** — una tienda es
solo datos (id + lista de ofertas), se abre por comando, pensado para
dispararse desde un NPC de [CustomNPCs
Unofficial](https://modrinth.com/mod/customnpcs-unofficial) (acción "run
command"). El único admin posible es OP global, sin sistema de dueños
por tienda — por eso la edición de ofertas vive entera en subcomandos,
no en una pestaña del menú.

```
/SunDEcoSystem shop create <id>
/SunDEcoSystem shop remove <id>
/SunDEcoSystem shop list
/SunDEcoSystem shop edit <id>                               -- editor grafico con pestañas
/SunDEcoSystem <id> info
/SunDEcoSystem <id> enable|disable
/SunDEcoSystem <id> offer add <precio> [descripcion...]    -- usa el item que tengas en la mano, descripcion opcional
/SunDEcoSystem <id> offer remove <indice>
/SunDEcoSystem <id> offer stock <indice> <cantidad>        -- -1 = infinito
/SunDEcoSystem open <id> <jugador>                          -- abre el menú de compra para ese jugador
/SunDEcoSystem help [pagina]
```

El menú de compra (`ShopMenu`) es un cofre vanilla de 6 filas, un item
real por oferta (con su NBT real, no un marcador de color) — sin
resourcepack ni mod de cliente. Click compra: valida solvencia, cobra,
entrega el item (lo suelta al suelo si el inventario está lleno, nunca
se pierde), descuenta stock si no es infinito, sincroniza el scoreboard
en el momento y registra la transacción. Si una oferta no tiene
descripción propia, se conserva el lore real del item (si tiene) en vez
de perderlo.

### Editor gráfico (`/SunDEcoSystem shop edit <id>`)

Alternativa a gestionar ofertas por comando: un menú con dos "pestañas"
(`ShopEditorMenu`) — Ofertas (lista + botón para añadir una nueva) y
Ajustes (activar/desactivar, contadores). [LightmansCurrency](https://modrinth.com/mod/lightmans-currency)
(Forge, mencionado como referencia) hace pestañas de verdad con
texturas propias, pero eso exige un mod/resourcepack en el cliente —
incompatible con que este mod sea server-side puro. Mismo concepto (un
icono que cambia lo que se ve debajo) con items vanilla normales en vez
de una barra lateral texturizada.

Al añadir o editar una oferta (`ShopOfferEditorMenu`) el item se coloca
en un slot real (arrastrado desde el inventario, como en un crafteo
normal). El precio se ajusta con una rejilla de 8 botones (2 filas x 4
columnas): fila de arriba suma (cristal verde), fila de abajo resta
(cristal rojo), columnas 10000/1000/100/1 — cada click repinta el precio
mostrado al momento, sin salir del menú. La descripción se escribe con
el mismo truco que usan las librerías tipo "AnvilGUI" de Bukkit/Spigot
desde hace años: se abre un yunque **100% vanilla** (`TextInputMenu`, ya
trae un cuadro de texto real, el de renombrar) y se intercepta el texto
escrito en vez de renombrar nada de verdad — cero mods ni resourcepacks
de cliente, funciona con cualquier launcher/cliente vanilla. (El precio
usaba el mismo truco al principio, pero el cliente vanilla solo activa
ese cuadro de texto si el yunque tiene algún item en el slot de entrada
— la primera versión lo dejaba vacío y no se podía escribir nada; de
paso que se cambió el precio a botones, se corrigió también para la
descripción poniendo un item de relleno sin significado propio.)

El item que se está subiendo a la venta nunca se pierde ni se duplica,
en ningún punto del flujo (colocado en su slot, cancelado, cerrado con
Escape a mitad de escribir la descripción...): si se cierra sin guardar
se devuelve al inventario del admin, pero **solo** si la oferta es
nueva (`offerIndex == -1`) — al editar una oferta ya existente el item
del slot es una copia de trabajo de lo que ya está en venta, no algo
que el admin haya puesto ahí, así que cancelar simplemente la descarta
en vez de devolverla (devolverla duplicaría el item de la tienda).
`TextInputMenu` (el yunque) también reabre el editor con el estado tal
cual estaba si se cierra sin pulsar Enter, en vez de perder el item que
había quedado en tránsito hacia la descripción.

## Saldo en el diálogo de un NPC (banquero)

Este mod no tiene ni necesita un "placeholder" propio de texto — no hay
PlaceholderAPI en el modpack (`SunDOrigins/modpack.json` real,
confirmado) y CustomNPCs Unofficial tampoco expone uno para scoreboards.
Lo que sí hay, y ya es lo que usan las tiendas (ver arriba, "accion 'run
command'"), es que un botón/línea de diálogo del NPC puede ejecutar un
comando de servidor. Ese comando puede ser un `/tellraw` 100% vanilla
con un componente `score` — el saldo se resuelve solo, en vivo, sin
tocar código de este mod para nada:

```
/tellraw @p {"text":"Tienes ","color":"yellow","extra":[{"score":{"name":"@p","objective":"sundeco_p:sunbit"}},{"text":" SunBits","color":"yellow"}]}
```

`@p` en el comando resuelve al jugador más cercano al NPC en el momento
de ejecutarse (el que está interactuando, si está pegado al NPC) —
mismo mecanismo que usa `CustomNpcs.cfg` en su propio
`DefaultInteractLine=Hello @p`. El objective es siempre
`sundeco_p:sunbit` (`EconomyManager.PRINCIPAL.objectiveName()`), la
misma fuente que ya mantiene sincronizada `ReconciliationService` en
todo momento — no puede quedar desfasado con lo que de verdad tiene el
jugador.

Alternativa más simple si el banquero no necesita decir la cifra dentro
de su propia frase: que la línea de diálogo simplemente le diga al
jugador que escriba `/dinero`.

## Historial de transacciones

Cada compra en tienda y cada `/pay` se registra en
`<mundo>/sundeconomysystem_transactions.json` — base para una futura
casa de subastas (mencionada en el diseño, no implementada aún) y para
depurar desfases entre el juego y la web.

## Dependencias

- [Numismatic Overhaul](https://modrinth.com/mod/numismatic-overhaul)
  `0.2.18+1.20` — capa física de moneda.
- [Cardinal Components API](https://modrinth.com/mod/cardinal-components-api)
  `5.2.3` — expone el purse (`CurrencyComponent`) del jugador.
- [owo-lib](https://modrinth.com/mod/owo-lib) `0.11.2+1.20` — dependencia
  de Numismatic Overhaul.
- [SunDScoreSync](https://github.com/IvanFreireDacoba/SunDScoreSync) —
  sincroniza el scoreboard `sundeco_p:sunbit` a MySQL para la web
  (dependencia lógica, no de Fabric — SunDEconomySystem solo escribe el
  scoreboard, cualquier mod que lo lea a MySQL sirve).

Las tres primeras son las versiones exactas ya desplegadas en SunD
Origins (confirmadas contra `modpack.json` real, no adivinadas).

## Estructura

Proyecto de una sola versión (Fabric 1.20.1, sin split `common/`+por
versión como SunDProtect/SunDAuthSystem/SunDScoreSync — no hace falta,
Numismatic Overhaul solo corre en SunD Origins).

- `numismatic/NumismaticBridge.java` — toda la lectura/escritura sobre
  la API real de Numismatic Overhaul (purse, monedas sueltas, money
  bags, cascada de cobro).
- `economy/` — registro de economías (`Economy`, `EconomyManager`) y
  reconciliación bidireccional (`ReconciliationService`).
- `shop/` — datos de tienda (`Shop`, `ShopOffer`) y persistencia JSON
  (`ShopManager`, mismo patrón que `RegionManager` de SunDProtect).
- `gui/ShopMenu.java` — vista de compra (`ChestMenu` vanilla).
- `gui/ShopEditorMenu.java` / `ShopOfferEditorMenu.java` / `TextInputMenu.java`
  — editor gráfico con pestañas (`/SunDEcoSystem shop edit`), edición de
  una oferta y el truco de yunque para texto libre.
- `command/` — `/pay` y `/SunDEcoSystem`.
- `transaction/TransactionLog.java` — historial de transacciones.

### Sobre `libs/`

`cardinal-components-api` se distribuye como un único jar que embebe
sus submódulos vía "jar-in-jar" (`META-INF/jars/*`, mecanismo estándar
de Fabric Loader). Fabric Loader los carga bien en producción y en
`runServer`, pero Loom no los añade al *classpath de compilación* —
`libs/cardinal-components-base-5.2.3.jar` y
`libs/cardinal-components-entity-5.2.3.jar` son los dos submódulos que
necesita este mod, extraídos a mano de ese mismo jar (MIT, igual que el
resto de Cardinal Components API) solo para que `javac` vea las clases;
en tiempo de ejecución los aporta el jar completo vía `modImplementation`
normal.

## Compilar

Requiere JDK 21+ (el runtime del propio servidor puede ser otro, esto es
solo para compilar).

```bash
./gradlew build   # jar en build/libs/sundeconomysystem-<version>.jar
```

## Instalación

Copia el jar (sin el `-sources.jar`) a `mods/`, junto a Fabric API,
Numismatic Overhaul, Cardinal Components API y owo-lib (ya deberían
estar si Numismatic Overhaul ya funciona en el servidor). Al arrancar se
generan `<mundo>/sundeconomysystem_shops.json` y
`<mundo>/sundeconomysystem_transactions.json`.

## Contribuciones

Se aceptan sugerencias y peticiones de funciones — abre un
[issue](https://github.com/IvanFreireDacoba/SunDEconomySystem/issues).

También se aceptan **pull requests**, siempre que vengan **en una rama
nueva** (nunca directamente contra `main`).

## Licencia

Licencia propia de SunD Studios ([`LICENSE`](LICENSE)), inspirada en el
principio ShareAlike de Creative Commons: cualquier derivado debe
distribuirse con esta misma licencia y siempre de forma gratuita — nadie
puede cobrar por el mod en sí (descarga, copia o instalación). Se puede
usar libremente en servidores de pago (rangos, cosméticos, suscripción...)
siempre que no se cobre por distribuir el mod en sí. Dar crédito se
agradece pero no es obligatorio; lo que sí está prohibido es apropiarse
de la autoría.

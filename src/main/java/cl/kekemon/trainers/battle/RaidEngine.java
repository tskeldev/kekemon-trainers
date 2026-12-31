package cl.kekemon.trainers.battle;

import com.cobblemon.mod.common.battles.runner.ShowdownService;

import java.util.Locale;
import java.util.UUID;

/**
 * Ajusta al boss dentro del motor de combate (Showdown): vida compartida entre todos los combates
 * de la raid y defensas/ataques aumentados. Cobblemon ejecuta como JavaScript los datos que recibe
 * por sendRegistryEntry, y desde ahí se alcanza el combate en curso.
 */
final class RaidEngine {
    /** Sin comentarios de línea: se envía todo en un solo renglón. */
    private static final String SCRIPT = """
            (function () {
              var stream = battleMap.get('%BATTLE%');
              if (!stream || !stream.battle) { return {}; }
              var raids = globalThis.kekemonRaids || (globalThis.kekemonRaids = {});
              var raid = raids['%RAID%'] || (raids['%RAID%'] = { pool: 1 });
              raid.k = %K%;
              var b = stream.battle;
              var p = b.sides[1] && b.sides[1].pokemon[0];
              if (!p || p.kekemonBoss) { return {}; }
              p.kekemonBoss = true;
              var factors = { atk: %ATK%, spa: %ATK%, def: %DEF%, spd: %DEF%, spe: 1.2 };
              Object.keys(factors).forEach(function (s) {
                p.storedStats[s] = Math.floor(p.storedStats[s] * factors[s]);
                if (p.baseStoredStats) { p.baseStoredStats[s] = Math.floor(p.baseStoredStats[s] * factors[s]); }
              });
              var shown = function () { return raid.pool <= 0 ? 0 : Math.max(1, Math.ceil(p.maxhp * raid.pool)); };
              var sync = function () {
                if (!p.hp || p.fainted || raid.pool <= 0) { return false; }
                var hp = shown();
                if (hp === p.hp) { return false; }
                p.hp = hp;
                b.add('-sethp', p, p.getHealth, '[silent]');
                return true;
              };
              var faint = p.faint;
              p.faint = function (source, effect) {
                if (this.hp > 0) { return 0; }
                return faint.call(this, source, effect);
              };
              p.damage = function (d, source, effect) {
                if (!this.hp || isNaN(d) || d <= 0) { return 0; }
                var before = raid.pool > 0 ? shown() : this.hp;
                var share = Math.max(1, d) / (this.maxhp * raid.k);
                var kind = effect || b.effect;
                if (kind && kind.effectType !== 'Move') {
                  share = kind.id === 'psn' || kind.id === 'tox' ? 0.03 : Math.min(share, 0.03);
                }
                raid.pool -= share;
                if (raid.pool < 0.000001) { raid.pool = 0; }
                this.hp = shown();
                var dealt = Math.max(1, before - this.hp);
                if (this.hp <= 0) { this.faint(source, effect); }
                return dealt;
              };
              p.heal = function (d) {
                if (!this.hp || isNaN(d) || d <= 0 || raid.pool <= 0) { return 0; }
                var before = shown();
                raid.pool = Math.min(1, raid.pool + d / (this.maxhp * raid.k));
                this.hp = shown();
                return this.hp - before;
              };
              p.sethp = function () { return 0; };
              var banned = ['superfang', 'ruination', 'naturesmadness', 'endeavor', 'painsplit', 'fissure',
                'guillotine', 'horndrill', 'sheercold', 'encore', 'disable', 'torment', 'destinybond',
                'perishsong', 'trick', 'switcheroo'];
              var use = b.actions.useMove;
              b.actions.useMove = function (move, user) {
                if (user && user.side !== p.side && banned.indexOf(b.dex.moves.get(move).id) >= 0) {
                  b.add('-fail', user);
                  return false;
                }
                return use.apply(this, arguments);
              };
              var request = b.makeRequest;
              b.makeRequest = function (type) { sync(); return request.call(this, type); };
              if (sync()) { b.sendUpdates(); }
              return {};
            })()
            """;

    static void apply(UUID battle, String raid, double hpFactor, double attack, double defence) {
        String script = SCRIPT.replace("%BATTLE%", battle.toString()).replace("%RAID%", raid)
                .replace("%K%", number(hpFactor)).replace("%ATK%", number(attack)).replace("%DEF%", number(defence))
                .replace('\n', ' ');
        ShowdownService.Companion.getService().sendRegistryEntry(script, "bagItem");
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }
}

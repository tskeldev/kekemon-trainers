import cl.kekemon.trainers.paste.*;
import java.util.*;

public class PasteParserTest {
    static void check(boolean c, String what) { if (!c) throw new AssertionError(what); }

    public static void main(String[] args) {
        FormCatalog c = new FormCatalog();
        // Datos de prueba: en el juego los aspectos salen de Cobblemon
        c.add("Raichu", null, Set.of());
        c.add("Raichu", "Alola", Set.of("test-alola"));
        c.add("Rotom", null, Set.of());
        c.add("Rotom", "Wash", Set.of("test-wash"));
        c.add("Oricorio", "Pom-Pom", Set.of("test-pompom"));
        c.add("Oricorio", "Pa'u", Set.of("test-pau"));
        c.add("Indeedee", "Female", Set.of("female"));
        PasteParser p = new PasteParser(c);

        var r = p.parse("""
            === [gen9vgc] prueba ===

            Chispas (Raichu-Alola) (F) @ Focus Sash
            Ability: Surge Surfer
            Level: 50
            Tera Type: Grass
            EVs: 4 HP / 252 SpA / 252 Spe
            Timid Nature
            IVs: 0 Atk
            - Psychic
            - Protect / Detect

            Rotom-Wash @ Leftovers
            - Hydro Pump

            Oricorio-Pom-Pom
            - Revelation Dance

            Oricorio-Pa’u
            - Revelation Dance

            Indeedee-F @ Psychic Seed
            - Follow Me
            """.replace("\n", "\r\n"));
        check(r.ok(), r.errors().toString());
        var a = r.team().get(0);
        check(a.nickname.equals("Chispas") && a.species.equals("Raichu-Alola") && a.gender.equals("F"), "cabecera");
        check(a.form.aspects().contains("test-alola"), "forma Alola");
        check(a.evs[3] == 252 && a.ivs[1] == 0 && a.ivs[0] == 31 && a.level == 50, "stats");
        check(a.moves.equals(List.of("Psychic", "Protect")), "movimientos");
        check(r.team().get(1).form.form().equals("Wash"), "Rotom");
        check(r.team().get(2).form.form().equals("Pom-Pom"), "Oricorio");
        check(r.team().get(4).form.form().equals("Female"), "Indeedee");

        var bad = p.parse("Rotom-Heat\n- Overheat");
        check(!bad.ok() && bad.team().get(0).form == null, "forma desconocida no debe caer a la base");
        check(!p.parse("Raichu\nEVs: 999 HP\n- Thunder").ok(), "EV fuera de rango");
        check(!p.parse("").ok(), "vacío");
        System.out.println("OK: todas las pruebas pasaron");
    }
}

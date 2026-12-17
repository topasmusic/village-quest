# Manuelle Stable-Abnahme

Für jede Zeile tatsächliches Ergebnis und SHA-256 der verwendeten Runtime-JAR
festhalten. Die Offline-Prüfungen ersetzen den Ingame-Nachweis nicht.

| Prüfung | 26.3 | 26.4 | 26.2 | 1.21.11 |
| --- | --- | --- | --- | --- |
| Regulärer Client-Start und frische Welt | NOT RUN | NOT RUN | NOT RUN | NOT RUN |
| 2.6.5-Weltkopie auf derselben Minecraft-Linie | NOT RUN | entfällt | NOT RUN | NOT RUN |
| Dedicated Server mit zwei Clients | NOT RUN | NOT RUN | NOT RUN | NOT RUN |
| Expedition, Ratssitz und Belohnungen im Spiel | NOT RUN | NOT RUN | NOT RUN | NOT RUN |
| Lokalisierung, UI, Schilder und Screenshots im Spiel | NOT RUN | NOT RUN | NOT RUN | NOT RUN |

- [ ] Auf einer frischen Welt das Einführungsjournal öffnen, Daily-Quest
  annehmen, Fortschritt verdienen, Belohnung abholen und neu anmelden.
  Questtracker verschieben, Status über Neustart prüfen und Quest abbrechen.
- [ ] Jeweils eine Kopie einer realen 2.6.5-Welt laden. Vorher und nachher
  aktiven Core-/Kingdom-Fortschritt, Archiv, Ruf, Währung, Inventar, Ruhezustand
  der Händler, Route und bestehende Quest-/Dorfblöcke vergleichen.
- [ ] Ohne Admin-Abkürzungen Odran und die Fährstraße annehmen. Aktive Orte,
  Karte, sichtbare Hinweise, falsche und richtige Rätsellösung, Ersatzhinweise
  und Neuladen während der Suche prüfen. Im Journey-Journal steht nur der
  erreichbare Expeditionspfad. Danach Burg, Krypta, Schmiede, letzte Wache,
  verlorene Lieferung und Werkstatt anspielen.
- [ ] Krönung, Ratssitz, Amtsrechte, Projektangebot, Abstimmung und Übergabe
  zwischen zwei Spielern prüfen. Nach Entzug eines Mandats einen bereits
  geöffneten Ratsdialog testen. Markt/Fracht mit vollem Inventar und
  zeitgleichen Aktionen prüfen.
- [ ] Teamquest mit zwei Spielern durchspielen. Hinweise, Karten, Entscheidung
  und Belohnung persönlich abgleichen. Abholung zweimal versuchen, Inventar
  füllen, neu anmelden und persönliche Reset-Bestätigung prüfen.
- [ ] Great Hall auf gültigem und blockiertem Gelände anlegen, Materialien
  abgeben, Ausbau freischalten, ein Original ausstellen und wieder entnehmen.
- [ ] Dedicated Server mit zur Linie passenden Java-/Fabric-Versionen starten.
  Zwei Clients verbinden, Quest und Handel unter Last prüfen, neu starten und
  die persistierten Zustände vergleichen. Als Spieler und OP prüfen, dass
  `/vq admin test27` und `/vq admin awtr` fehlen und der normale Journalzugang
  bestehen bleibt.
- [ ] DE, EN, ES und FR in mindestens drei GUI-Skalierungen sichten. Aktuelle
  native Bilder der Journey-Ansicht, Fährstraße, des Ratssitzes und der Halle
  für die spätere Galerie erfassen.

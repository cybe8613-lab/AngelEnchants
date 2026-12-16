# AngelEnchants (бывший FusionEnchants) — Purpur/Paper 1.21.11

Сборка: Java 21 + Maven → `mvn clean package` → `target/AngelEnchants-1.0.0.jar` в `plugins/`.
Без Maven: залей папку на GitHub, workflow соберёт джар (Actions → Artifacts).

## Что сделано
- Плагин переименован в AngelEnchants. Команда `/angelenchants <ЧАР> <ник>` (старый `/topkaEnchants` работает как алиас;
  права `angelenchants.admin` или старое `topkaEnchants.admin`).
- Чары те же: LIGHTNER_BOOK, STEALER_BOOK, DRILL_BOOK, WISDOM_BOOK, WOODCUTTER_BOOK, TELEPATION_BOOK.
- Новый чар AUTOSMELT_BOOK (автопереплавка), настройки в config.yml → autosmelt.
- Несколько чаров на одном предмете (убраны запреты бур↔лесоруб/телепатия и светлячок↔грабитель).
  Накладываются через наковальню: предмет в левый слот, книга в правый, клик по результату.

## Перенос со старого
Скопируй свой старый `plugins/FusionEnchants/config.yml` в `plugins/AngelEnchants/` и добавь в него блок `autosmelt:`
из нового config.yml. Старые предметы и книги продолжают работать.

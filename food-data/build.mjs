import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const dest = path.resolve(here, "../app/src/main/assets/foods.json");
const upstream = process.argv[2];
if (!upstream) throw new Error("Usage: node food-data/build.mjs PATH_TO_USDA_SR_LEGACY_CSV_DIRECTORY");

function csvRows(file) {
  const lines = fs.readFileSync(path.join(upstream, file), "utf8").trimEnd().split(/\r?\n/);
  const fields = line => [...line.matchAll(/(?:"((?:[^"]|"")*)"|([^,]*))(?:,|$)/g)]
    .map(match => match[1]?.replace(/""/g, '"') ?? match[2]);
  const keys = fields(lines.shift());
  return lines.map(line => Object.fromEntries(fields(line).slice(0, keys.length).map((value, index) => [keys[index], value])));
}
const config = file => fs.readFileSync(path.join(here, file), "utf8").trimEnd().split(/\r?\n/)
  .filter(line => !line.startsWith("#") && line.trim()).map(line => line.split("|"));
const foods = new Map();
const base = config("ingredients.txt");
const ids = new Set(base.map(entry => entry[1]));
const nutritionIds = ["1008", "1003", "1005", "1004"];
const sourceFoods = new Map(csvRows("food.csv").map(row => [row.fdc_id, row.description]));
const nutrition = new Map([...ids].map(id => [id, new Map()]));
for (const row of csvRows("food_nutrient.csv")) {
  if (ids.has(row.fdc_id) && nutritionIds.includes(row.nutrient_id)) {
    if (row.amount === "" || !Number.isFinite(Number(row.amount))) throw new Error("Invalid nutrient: " + row.id);
    nutrition.get(row.fdc_id).set(row.nutrient_id, Number(row.amount));
  }
}
const round = number => Math.round(number * 1000) / 1000;
const units = new Map([...ids].map(id => [id, {}]));
for (const row of csvRows("food_portion.csv")) {
  if (!ids.has(row.fdc_id)) continue;
  const weight = Number(row.gram_weight);
  if (Number(row.amount) !== 1 || !(weight > 0)) continue;
  const modifier = row.modifier.toLowerCase().trim();
  const label = /^(1 )?cup$/.test(modifier) ? "پیمانه"
    : /^(1 )?tablespoon$|^tbsp$/.test(modifier) ? "قاشق غذاخوری"
    : /^(1 )?(medium|large)( \([^)]*\))?$/.test(modifier) ? "عدد"
    : /^(1 )?slice$/.test(modifier) ? "برش"
    : /^(1 )?piece$/.test(modifier) ? "تکه" : null;
  if (label && !(label in units.get(row.fdc_id))) units.get(row.fdc_id)[label] = weight;
}
for (const [id, fdc, name, aliases, tags, allergens] of base) {
  if (foods.has(id) || !sourceFoods.has(fdc)) throw new Error("Invalid food: " + id);
  const values = nutritionIds.map(nutrient => nutrition.get(fdc).get(nutrient));
  if (values.some(value => value === undefined)) throw new Error("Missing nutrient for " + fdc);
  foods.set(id, { id, name, aliases: aliases.split("،").filter(Boolean), nutrition: values,
    units: units.get(fdc), tags: tags.split(" ").filter(Boolean), allergens: allergens.split(" ").filter(Boolean),
    known: true, ingredients: name, source: "USDA SR Legacy · " + fdc, sourceDescription: sourceFoods.get(fdc) });
}
const water = { name: "آب", nutrition: [0, 0, 0, 0], allergens: [] };
const recipes = config("recipes.txt");
for (const [id, name, aliases, tags, weight, recipe, portion] of recipes) {
  const cookedWeight = Number(weight);
  if (foods.has("recipe-" + id) || !(cookedWeight > 0)) throw new Error("Invalid recipe: " + id);
  const parts = recipe.split(" ").map(item => {
    const [ingredient, grams] = item.split(":");
    const food = ingredient === "water" ? water : foods.get(ingredient);
    if (!food || !(Number(grams) > 0)) throw new Error("Unknown ingredient " + ingredient + " in " + id);
    return { food, grams: Number(grams), id: ingredient };
  });
  const totals = nutritionIds.map((_, index) => round(
    parts.reduce((sum, item) => sum + item.food.nutrition[index] * item.grams, 0) / cookedWeight));
  const serving = portion === undefined
    ? Math.round(cookedWeight / (tags.includes("snack") || tags === "breakfast" ? 1 : 2))
    : Number(portion);
  if (!(serving > 0 && serving <= cookedWeight)) throw new Error("Invalid serving for " + id);
  // These calculated portions describe this exact formulation. They do not describe every regional recipe.
  foods.set("recipe-" + id, { id: "recipe-" + id, name, aliases: aliases.split("،"), nutrition: totals,
    units: { "وعده": serving }, tags: tags.trim().split(" ").filter(Boolean), known: true,
    allergens: [...new Set(parts.flatMap(item => item.food.allergens))],
    ingredients: parts.map(item => item.food.name).join("، "), source: "دستور مرجع آزمایشی · " + id,
    derived: true, recipe: parts.map(({ id, grams }) => ({ id, grams })), finalGrams: cookedWeight });
}
fs.mkdirSync(path.dirname(dest), { recursive: true });
fs.writeFileSync(dest, JSON.stringify([...foods.values()], null, 2) + "\n", "utf8");
console.log("Generated " + foods.size + " foods (" + base.length + " USDA, " + recipes.length + " recipes).");

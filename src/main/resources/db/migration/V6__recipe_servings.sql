-- Servings scaling. A recipe keeps its ingredients exactly as the source gives them; what goes on the shopping list is
-- each amount times servings / base_servings.
--   base_servings: how many servings the stored amounts make (from the recipe page or document, or given by the user).
--   servings:      how many servings the user is cooking for.
-- Both are NULL when unknown, and then nothing is scaled: existing recipes keep behaving exactly as before.
ALTER TABLE recipes ADD COLUMN base_servings INTEGER;
ALTER TABLE recipes ADD COLUMN servings INTEGER;

ALTER TABLE recipes ADD CONSTRAINT ck_recipes_servings_positive
    CHECK ((base_servings IS NULL OR base_servings > 0) AND (servings IS NULL OR servings > 0));
-- Scaling needs to know what the amounts are for.
ALTER TABLE recipes ADD CONSTRAINT ck_recipes_servings_need_base
    CHECK (servings IS NULL OR base_servings IS NOT NULL);

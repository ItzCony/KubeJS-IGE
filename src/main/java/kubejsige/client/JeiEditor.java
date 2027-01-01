package kubejsige.client;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import kubejsige.KubeJsIge;

/** Shows the list of JEI beside a recipe, from which items can be dragged into its slots. JEI finds this class by its annotation. */
@JeiPlugin
public final class JeiEditor implements IModPlugin {
    private record Area(Class<? extends Screen> screenClass, int guiLeft, int guiTop, int guiXSize, int guiYSize, int screenWidth, int screenHeight) implements IGuiProperties {}

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(KubeJsIge.MODID, "jei");
    }

    /** Categories mostly have the name of the recipe type; those give the editor names and icons for other mods. */
    @Override
    @SuppressWarnings("removal") // what stands in for the three lists is missing in the older JEI 19, which will do as well
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        EditorClient.inJei = () -> Stream.of(runtime.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK),
                        runtime.getBookmarkOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK),
                        runtime.getRecipesGui().getIngredientUnderMouse(VanillaTypes.ITEM_STACK).orElse(null))
                .filter(Objects::nonNull).findFirst().orElse(ItemStack.EMPTY);
        IRecipeManager recipes = runtime.getRecipeManager();
        recipes.createRecipeCategoryLookup().includeHidden().get().forEach(category -> {
            String type = category.getRecipeType().getUid().toString();
            Schema.TITLES.put(type, category.getTitle());
            recipes.createRecipeCatalystLookup(category.getRecipeType()).getItemStack().findFirst().ifPresent(stack -> Schema.STATIONS.put(type, stack));
        });
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(EditScreen.class, screen -> screen.width <= 0 ? null
                : new Area(EditScreen.class, 0, 0, screen.right(), screen.height, screen.width, screen.height));
        registration.addGhostIngredientHandler(EditScreen.class, new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(EditScreen screen, ITypedIngredient<I> ingredient, boolean start) {
                FluidStack fluid = ingredient.getIngredient() instanceof FluidStack stack ? stack : FluidStack.EMPTY;
                if (fluid.isEmpty() && ingredient.getItemStack().isEmpty()) {
                    return List.of();
                }
                return screen.slots().stream().filter(slot -> slot.isFluid() != fluid.isEmpty()).<Target<I>>map(slot -> new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return new Rect2i(slot.getX(), slot.getY(), slot.getWidth(), slot.getHeight());
                    }

                    @Override
                    public void accept(I dropped) {
                        if (slot.isFluid()) {
                            slot.accept(fluid.getFluid());
                        } else {
                            slot.accept(ingredient.getItemStack().get().copy(), Screen.hasShiftDown());
                        }
                    }
                }).toList();
            }

            @Override
            public void onComplete() {}
        });
    }
}

package com.vaadin.bakery.catalogue.ui;

import com.vaadin.bakery.catalogue.Allergen;
import com.vaadin.bakery.catalogue.CatalogueService;
import com.vaadin.bakery.catalogue.Category;
import com.vaadin.bakery.catalogue.Product;
import com.vaadin.bakery.catalogue.ProductImages;
import com.vaadin.bakery.base.Money;
import com.vaadin.bakery.catalogue.VatRate;
import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.checkbox.CheckboxGroupVariant;
import com.vaadin.flow.component.checkbox.Switch;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.combobox.PartialMatchMode;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.bakery.base.SafeHtml;
import com.vaadin.bakery.base.ui.BackClosable;
import com.vaadin.flow.component.markdown.Markdown;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.UploadButton;
import com.vaadin.flow.component.upload.UploadDropZone;
import com.vaadin.flow.component.upload.UploadFileList;
import com.vaadin.flow.component.upload.UploadManager;
import com.vaadin.flow.data.binder.BeanValidationBinder;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.function.SerializableConsumer;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.signals.local.ValueSignal;
import java.util.List;

/**
 * The product editor.
 *
 * Three 25.3 pieces meet here: the category picker matches on any fragment
 * rather than a prefix, the description preview is the same Markdown component
 * the public page uses bound to the same signal, and the photo can arrive by
 * drop, by button or from the clipboard.
 */
public class ProductEditor extends Dialog {

    private final BeanValidationBinder<Product> binder = new BeanValidationBinder<>(Product.class);
    private final ValueSignal<String> description = new ValueSignal<>("");
    private final com.vaadin.flow.component.textfield.TextArea descriptionArea =
            new com.vaadin.flow.component.textfield.TextArea();
    private final CatalogueService catalogue;
    /**
     * The photo, held here rather than made inside the image area, because
     * opening the editor has to show the picture the product already has. It
     * only ever had a source after somebody uploaded one, so an existing
     * product opened with an empty frame and looked like a product with no
     * photograph.
     */
    private final Image image = new Image();
    private Product product;
    private final SerializableConsumer<Product> onSaved;
    /** A photo chosen before the product has a row to store it against. */
    private PendingPhoto pendingPhoto;

    private record PendingPhoto(String filename, String contentType, byte[] data) implements java.io.Serializable {
    }

    public ProductEditor(CatalogueService catalogue, List<Category> categories, List<Allergen> allergens,
            SerializableConsumer<Product> onSaved) {
        // Full screen on a phone, so back has to close it rather than leave.
        com.vaadin.bakery.base.ui.BackClosable.dialog(this);
        this.catalogue = catalogue;
        Translations.bind(this, this::setHeaderTitle, "admin.product.edit");
        setWidth("62rem");

        var name = new TextField();
        Translations.bind(name, name::setLabel, "admin.product.name");
        // Money, not cents. The column beside it reads "2,90 €" and a field
        // that answers "290" to the same question is a field somebody will
        // eventually type 2.9 into. The storage is unchanged: the converter is
        // the only place the two representations meet.
        var price = new com.vaadin.flow.component.textfield.BigDecimalField();
        price.setSuffixComponent(new com.vaadin.flow.component.html.Span(
                Money.CURRENCY.getSymbol(java.util.Locale.of("es", "ES"))));
        Translations.bind(price, price::setLabel, "admin.product.price");
        Translations.bind(price, price::setHelperText, "admin.product.price.helper");
        var stock = new IntegerField();
        Translations.bind(stock, stock::setLabel, "admin.product.stock");
        var leadTime = new IntegerField();
        Translations.bind(leadTime, leadTime::setLabel, "admin.product.leadTime");

        var category = new ComboBox<Category>();
        BackClosable.dropdown(category);
        Translations.bind(category, category::setLabel, "admin.product.category");
        category.setItems(categories);
        category.setItemLabelGenerator(Category::getName);
        // Any fragment, not just the beginning: "cake" should find "Celebration cake".
        category.setPartialMatchMode(PartialMatchMode.FIRST_MATCH);

        var vat = new Select<VatRate>();
        BackClosable.dropdown(vat);
        Translations.bind(vat, vat::setLabel, "admin.product.vat");
        vat.setItems(VatRate.values());
        // The kind and what it is worth today, so the choice is not a guess.
        Translations.onLocale(vat, locale -> vat.setItemLabelGenerator(rate -> getTranslation(locale,
                "catalogue.vat.withPercent", getTranslation(locale, rate.translationKey()),
                catalogue.vatPercent(rate))));

        // Every allergen at once, ticked or not, rather than a dropdown: there
        // are fourteen, nobody needs to search them, and on a phone a list of
        // checkboxes needs no overlay at all.
        var allergenPicker = new CheckboxGroup<Allergen>();
        Translations.bind(allergenPicker, allergenPicker::setLabel, "admin.product.allergens");
        allergenPicker.setItems(allergens);
        allergenPicker.addClassName("product-editor__allergens");
        // Lumo lays them out in a row already, Aura needs asking.
        allergenPicker.addThemeVariants(CheckboxGroupVariant.AURA_HORIZONTAL);
        Translations.onLocale(allergenPicker, locale -> allergenPicker.setItemLabelGenerator(
                allergen -> getTranslation(locale, allergen.translationKey())));

        var available = new Switch();
        Translations.bind(available, available::setLabel, "admin.product.available");
        var featured = new Switch();
        Translations.bind(featured, featured::setLabel, "admin.product.featured");

        var markdown = descriptionArea;
        Translations.bind(markdown, markdown::setLabel, "admin.product.description");
        markdown.setValueChangeMode(ValueChangeMode.LAZY);
        markdown.setHeight("12rem");
        var preview = new Markdown(description);
        preview.addClassName("product-editor__preview");
        // Cleaned, because that is what the public page renders. Setting the
        // raw value here made the preview flatter the author: anything the
        // safelist strips looked fine while writing it and vanished for
        // everybody else.
        markdown.addValueChangeListener(event -> description.set(SafeHtml.clean(event.getValue())));

        binder.bind(name, "name");
        binder.forField(price)
                .withConverter(
                        amount -> amount == null ? null
                                : amount.movePointRight(2)
                                        .setScale(0, java.math.RoundingMode.HALF_UP).intValue(),
                        cents -> cents == null ? null : java.math.BigDecimal.valueOf(cents, 2))
                .bind("priceCents");
        binder.bind(stock, "stockToday");
        binder.bind(leadTime, "leadTimeDays");
        binder.bind(category, "category");
        binder.bind(vat, "vatRate");
        binder.bind(available, "available");
        binder.bind(featured, "featured");
        binder.bind(markdown, "descriptionMarkdown");
        binder.forField(allergenPicker).bind(
                item -> item.getAllergens(),
                (item, value) -> item.setAllergens(new java.util.LinkedHashSet<>(value)));

        // Four narrow columns rather than two wide ones, so that the fields
        // that belong together can share a line: what it is called and what it
        // is, then what it costs, then the four small facts about a day's
        // baking. A price and its VAT rate on separate lines read as two
        // unrelated numbers.
        var form = new FormLayout(name, category, price, vat, stock, leadTime, available, featured,
                allergenPicker);
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1),
                new FormLayout.ResponsiveStep("22rem", 2),
                new FormLayout.ResponsiveStep("32rem", 4));
        form.setColspan(name, 2);
        form.setColspan(category, 2);
        form.setColspan(price, 2);
        form.setColspan(vat, 2);
        form.setColspan(allergenPicker, 4);

        var editorSide = new Div(form);
        editorSide.addClassName("product-editor__form");
        var previewSide = new Div(imageArea());
        previewSide.addClassName("product-editor__preview-side");

        // The words and what they will look like, side by side and across the
        // whole editor. A preview under a picture in a two fifths column was
        // narrower than the text it was previewing.
        // The preview is labelled the way the field beside it is, so the two
        // halves read as what they are: what is typed, and what it shows.
        var previewBox = new Labelled(preview);
        Translations.bind(previewBox, previewBox::setLabel, "admin.product.preview");
        previewBox.addClassName("product-editor__preview-box");
        var describe = new Div(markdown, previewBox);
        describe.addClassName("product-editor__description");

        var content = new Div(editorSide, previewSide, describe);
        content.addClassName("product-editor__layout");
        add(content);

        this.onSaved = onSaved;
        var save = Translations.bindText(new Button("", event -> saveIfValid()), "admin.save");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        getFooter().add(Translations.bindText(new Button("", event -> close()), "admin.cancel"), save);
    }

    /** Drop zone, button and file list, all driven by one upload manager. */
    /**
     * A field label over something that is not a field: the preview, and the
     * photograph a photo is dropped on. The same label part as the inputs
     * beside them, with the same type and spacing in either theme, which a
     * label of our own could only imitate.
     */
    private static final class Labelled extends com.vaadin.flow.component.customfield.CustomField<String> {

        Labelled(com.vaadin.flow.component.Component content) {
            add(content);
        }

        @Override
        protected String generateModelValue() {
            return null;
        }

        @Override
        protected void setPresentationValue(String value) {
        }
    }

    /** Test seam: the field a description is typed into. */
    com.vaadin.flow.component.textfield.TextArea descriptionField() {
        return descriptionArea;
    }

    /** Test seam: what the preview is showing, which is a signal and not a getter. */
    String previewContent() {
        return description.peek();
    }

    /** Test seam: where the photo frame is pointing, if anywhere. */
    String photoSource() {
        return image.getSrc();
    }

    private Div imageArea() {
        image.addClassName("product-editor__image");

        var handler = UploadHandler.inMemory((metadata, data) ->
                store(metadata.fileName(), metadata.contentType(), data, image));

        var manager = new UploadManager(this, handler);
        manager.setMaxFiles(1);
        manager.setMaxFileSize(2L * 1024 * 1024);
        manager.setAcceptedMimeTypes("image/png", "image/jpeg", "image/webp");

        // A pencil over the corner of the photograph rather than a button in
        // words under it: the photograph is the control. The words stay, as
        // the accessible name and the tooltip.
        var button = new UploadButton(manager);
        button.setIcon(new Icon(VaadinIcon.PENCIL));
        button.addThemeVariants(ButtonVariant.PRIMARY);
        button.addClassName("product-editor__image-choose");
        Translations.bind(button, text -> {
            button.setAriaLabel(text);
            button.setTooltipText(text);
        }, "admin.product.image.choose");
        var fileList = new UploadFileList(manager);
        fileList.addClassName("product-editor__image-progress");

        // The whole photograph is where a photo is dropped, so there is no
        // separate box to aim at: the drop zone wraps the picture, and the
        // component draws its own overlay while something is dragged over it.
        var frame = new Div(image, button, fileList);
        frame.addClassName("product-editor__image-frame");
        var dropZone = new UploadDropZone(frame, manager);
        dropZone.addClassName("product-editor__dropzone");

        // The same photo, pasted. Somebody with a phone photo in the clipboard
        // should not have to save it to disk first.
        com.vaadin.flow.component.clipboard.Clipboard.onFilePaste(dropZone, handler);

        // What to do with the photograph, said where the inputs say what they
        // are for: as a label above it.
        var labelled = new Labelled(dropZone);
        Translations.bind(labelled, labelled::setLabel, "admin.product.image.hint");
        labelled.addClassName("product-editor__image-field");

        var area = new Div(labelled);
        area.addClassName("product-editor__image-area");
        return area;
    }

    /** What the save button does, and a test seam for it. */
    void saveIfValid() {
        if (binder.writeBeanIfValid(product)) {
            var saved = catalogue.save(product);
            if (pendingPhoto != null) {
                catalogue.storeImage(saved, pendingPhoto.filename(), pendingPhoto.contentType(), pendingPhoto.data());
                pendingPhoto = null;
            }
            onSaved.accept(saved);
            close();
        }
    }

    /** Test seam: a photo arriving, by upload, drop or paste. */
    void receivePhoto(String filename, String contentType, byte[] data) {
        store(filename, contentType, data, image);
    }

    private void store(String filename, String contentType, byte[] data, Image image) {
        try {
            if (product.getId() == null) {
                // No row to store it against yet: it waits for the save, and
                // the frame shows the bytes themselves meanwhile.
                catalogue.checkImage(contentType, data);
                pendingPhoto = new PendingPhoto(filename, contentType, data);
                image.setSrc("data:" + contentType + ";base64," + java.util.Base64.getEncoder().encodeToString(data));
                return;
            }
            catalogue.storeImage(product, filename, contentType, data);
            image.setSrc(ProductImages.url(product, true) + "?v=" + System.nanoTime());
        } catch (com.vaadin.bakery.base.error.DomainException failure) {
            Notification.show(getTranslation(failure.translationKey(), failure.arguments()));
        }
    }

    public void editProduct(Product toEdit) {
        this.product = toEdit;
        pendingPhoto = null;
        Translations.bind(this, this::setHeaderTitle, "admin.product.edit");
        binder.readBean(toEdit);
        description.set(toEdit.getDescriptionMarkdown() == null ? "" : toEdit.getDescriptionMarkdown());
        showPhoto(toEdit);
        open();
    }

    /**
     * Whatever this product's picture already is: an uploaded one, the seeded
     * file, or the category placeholder. Same order the catalogue uses, so the
     * editor shows what the shop shows.
     */
    private void showPhoto(Product shown) {
        if (shown == null || shown.getId() == null) {
            image.setSrc(ProductImages.PLACEHOLDER);
            return;
        }
        image.setSrc(ProductImages.url(shown, catalogue.image(shown).isPresent())
                + "?v=" + System.nanoTime());
        image.setAlt(shown.getName() == null ? "" : shown.getName());
    }

    /**
     * A blank product, in the same editor. The slug is left empty on purpose:
     * the catalogue derives it from the name when it saves, so nobody is asked
     * to invent a URL.
     */
    public void newProduct() {
        var blank = new Product();
        blank.setCategory(catalogue.categories().stream().findFirst().orElse(null));
        this.product = blank;
        pendingPhoto = null;
        Translations.bind(this, this::setHeaderTitle, "admin.product.new");
        binder.readBean(blank);
        description.set("");
        showPhoto(blank);
        open();
    }
}

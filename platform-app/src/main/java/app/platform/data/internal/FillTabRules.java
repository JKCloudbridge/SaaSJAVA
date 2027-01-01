package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.FillTab;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * What a started fill-in fixes on its record (AP2, ADR-0333): the link to its document, and the field that gave the
 * fill-in its plant, which the fill-in carries for good. Any object whose file declares a fill-in tab.
 */
@Component
class FillTabRules implements RecordWriteRule {

    private final Metadata metadata;

    FillTabRules(Metadata metadata) {
        this.metadata = metadata;
    }

    @Override
    public String object() {
        return "";
    }

    @Override
    public boolean serves(String objectApiName) {
        return metadata.object(objectApiName)
                .map(object -> !object.behaviour().screens().fillTabs().isEmpty()).orElse(false);
    }

    @Override
    public Set<String> writes() {
        return Set.of();
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        return Changes.none();
    }

    @Override
    public Set<String> lockedFields(DataRecord current) {
        Set<String> locked = new LinkedHashSet<>();
        for (FillTab tab : metadata.object(current.objectApiName()).map(ObjectDefinition::behaviour)
                .map(behaviour -> behaviour.screens().fillTabs()).orElse(java.util.List.of())) {
            if (current.fields().get(tab.fillField()) != null) {
                locked.add(tab.templateField());
                locked.add(tab.plantField());
            }
        }
        return locked;
    }

    @Override
    public String lockedWords() {
        return "A form that was started cannot be changed, and neither can the plant it was started for.";
    }
}

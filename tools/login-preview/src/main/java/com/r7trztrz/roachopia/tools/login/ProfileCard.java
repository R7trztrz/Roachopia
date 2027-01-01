package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.core.live.auth.LoginIdentity;
import javafx.geometry.Pos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

import java.io.ByteArrayInputStream;

import static com.r7trztrz.roachopia.tools.login.LoginPane.text;

/**
 * Only populate display nodes when the owner explicitly opts out of privacy mode.
 *
 * @author Simon Tian
 */
final class ProfileCard extends VBox {
    private final CheckBox privacy = new CheckBox(text("private"));
    private final Label nickname = new Label();
    private final Label uid = new Label();
    private final Label room = new Label();
    private final ImageView image = new ImageView();
    private LoginIdentity identity;
    private Image picture;
    private long pictureVersion;
    private boolean searching;

    ProfileCard() {
        setSpacing(10);
        setAlignment(Pos.CENTER);
        image.setFitHeight(72);
        image.setFitWidth(72);
        image.setClip(new Circle(36, 36, 36));
        var person = new SVGPath();
        person.setContent("M0 -20 A9 9 0 1 1 0 -2 A9 9 0 1 1 0 -20 M-18 19 Q-18 2 0 2 Q18 2 18 19Z");
        person.getStyleClass().add("mark");
        var background = new Circle(36, javafx.scene.paint.Color.web("#ddf1e6"));
        person.visibleProperty().bind(image.imageProperty().isNull());
        privacy.setId("private");
        privacy.setSelected(true);
        privacy.setOnAction(e -> render());
        nickname.setId("nickname");
        nickname.setMaxWidth(224);
        nickname.setAlignment(Pos.CENTER);
        nickname.getStyleClass().add("profile-name");
        uid.setId("uid");
        room.setId("room");
        getChildren().addAll(new StackPane(background, person, image), nickname, uid, room, privacy);
        setVisible(false);
    }

    void show(LoginIdentity account) {
        if (identity == null) searching = account.roomId().isEmpty();
        identity = account;
        setVisible(true);
        render();
    }

    void update(boolean lookingUp, long version, byte[] bytes) {
        searching = lookingUp;
        if (bytes != null && version > pictureVersion) {
            pictureVersion = version;
            var candidate = new Image(new ByteArrayInputStream(bytes), 72, 72, true, true);
            if (!candidate.isError()) picture = candidate;
        }
        render();
    }

    javafx.beans.value.ObservableBooleanValue privacy() { return privacy.selectedProperty(); }
    String suggestion() { return identity == null ? "" : identity.roomId().orElse(""); }

    long pictureVersion() { return pictureVersion; }
    boolean hasPicture() { return picture != null; }

    private void render() {
        if (identity == null) return;
        boolean hidden = privacy.isSelected();
        image.setImage(hidden ? null : picture);
        nickname.setText(hidden ? text("hidden") : identity.nickname().orElse(text("fallback")));
        uid.setText(text("uid").formatted(hidden ? "••••••" : identity.userId()));
        room.setText(text("room").formatted(hidden ? "••••••"
                : identity.roomId().orElse(text(searching ? "querying" : "unavailable"))));
    }

    void clear() {
        setVisible(false);
        identity = null;
        picture = null;
        pictureVersion = 0;
        image.setImage(null);
        privacy.setSelected(true);
        nickname.setText("");
        uid.setText("");
        room.setText("");
    }
}

(ns settlement.rendering
  (:require [clojure.java.io :as io]
            [clojure.edn :as edn]
            [settlement.config :as config]
            [settlement.architecture :as architecture]
            [settlement.landscape :as landscape]
            [settlement.layout :as layout]
            [settlement.road-art :as road-art]
            [settlement.visual-v5 :as v5]
            [settlement.visual-v6 :as v6]
            [settlement.massive-mountain :as mountain]
            [settlement.mountain-lake :as lake]
            [settlement.desert-canyon :as canyon]
            [settlement.canyon-system :as canyon-system]
            [settlement.biome-polish :as biome-polish]
            [settlement.relief :as relief]
            [settlement.forest :as forest]
            [settlement.meadows :as meadows]
            [settlement.wetlands :as wetlands]
            [settlement.water-study :as water-study]
            [settlement.world-props :as world-props]
            [settlement.world-terrain :as world-terrain]
            [settlement.southern :as southern]
            [settlement.southern-art :as southern-art]
            [settlement.mountain-system :as mountain-system]
            [settlement.effects :as effects]
            [settlement.ui-theme :as theme]
            [settlement.buildings :as buildings])
  (:import [javax.imageio ImageIO]
           [java.awt AlphaComposite Color Font Graphics2D RenderingHints]
           [java.awt.image BufferedImage]
           [java.util LinkedHashMap]))

(def map-size config/world-width)
(def tile-size config/tile-size)
(def world-pixel-width (* config/world-width tile-size))
(def world-pixel-height (* config/world-height tile-size))

(defn camera [player width height]
  (let [width (max 1 (min width world-pixel-width))
        height (max 1 (min height world-pixel-height))
        center-x (+ (* (:x player 0) tile-size) (quot tile-size 2))
        center-y (+ (* (:y player 0) tile-size) 37)
        clamp (fn [value maximum] (max 0 (min maximum value)))]
    {:x (clamp (- center-x (quot width 2)) (- world-pixel-width width))
     :y (clamp (- center-y (quot height 2)) (- world-pixel-height height))
     :width width :height height}))

(defn raster-origin [{:keys [x y]}]
  [(Math/round (double x)) (Math/round (double y))])

(defn visible-cells [{:keys [x y width height]} margin]
  (let [first-cell (fn [p] (max 0 (- (long (Math/floor (/ p tile-size))) margin)))
        end-cell (fn [p extent limit]
                   (min limit (+ margin (long (Math/ceil (/ (+ p extent) tile-size))))))]
    (for [cy (range (first-cell y) (end-cell y height config/world-height))
          cx (range (first-cell x) (end-cell x width config/world-width))]
      [cx cy])))

(defn intersects? [camera {:keys [x y width height]}]
  (and (< x (+ (:x camera) (:width camera)))
       (< y (+ (:y camera) (:height camera)))
       (> (+ x width) (:x camera)) (> (+ y height) (:y camera))))

(defn- visual-path [folder file]
  (str "images/visual_v3/" (name folder) "/" file ".png"))

(def ^:private visual-groups
  {:vegetation {:bush "bush" :berry-bush "berry_bush" :mushroom-red "mushrooms"
                :mushroom-green "mushroom_group" :mushroom-group "mushroom_group"
                :stump "stump" :fallen-tree "fallen_tree" :fern "fern" :marsh-fern "fern" :reeds "reeds"
                :tall-grass "tall_grass" :white-flowers "white_flowers"
                :yellow-flowers "yellow_flowers" :blue-flowers "blue_flowers"}
   :mountains {:stone "small_rock" :stone-alt "medium_rock" :large-boulder "large_boulder"
               :mossy-rock "mossy_rock" :mountain "mountain" :snow-mountain "snow_mountain"
               :rock-peak "rock_peak" :cliff "cliff" :cave "cave" :gold-ore "gold_ore"
               :iron-ore "iron_ore" :crystals "crystals"}
   :desert {:cactus "cactus" :flowering-cactus "flowering_cactus" :dry-bush "dry_bush"
            :bones "bones" :sand-boulders "sand_boulders" :sand-rocks "sand_rocks" :palm "palm"}
   :buildings {:house "neutral_house" :blue-house "blue_house" :red-house "red_house"
               :wooden-fence "fence" :sign "sign" :mine "mine" :tent "tent"
               :watchtower "watchtower" :sawmill "sawmill" :gate "gate"
               :blue-flag "blue_flag" :red-flag "red_flag"}
   :resources {:log-bundle "log_bundle" :stone-pile "stone_pile"
               :barrel "barrel" :crate "crate" :chest "chest"}
   :decorations {:well "well" :shore-rocks "shore_rocks" :campfire "campfire"}})

(def ^:private v4-props
  {:raider-tent 112 :ruined-wall 128 :boardwalk 110 :ember-pit 54 :cairn 55
   :bank-stones 54 :rushes 58 :dune-grass 55 :forest-fern 60 :lantern 56 :islet 128})

(def ^:private ridge-kinds #{:massif :escarpment :snow-ridge :sand-ridge})
(defn- v41-path [file] (str "images/visual_v4_1/" file ".png"))

(def sprite-paths
  (into {:tree "images/nature_v3/pine.png"
         :tree-small "images/nature_v3/birch.png"
         :tree-tall "images/nature_v3/spruce.png"
         :broadleaf-tree "images/nature_v3/broadleaf_tree.png"
         :autumn-tree "images/nature_v3/autumn_tree.png"
         :dead-tree "images/nature_v3/dead_tree.png"}
        (concat (for [[folder paths] visual-groups [kind file] paths]
                  [kind (visual-path folder file)])
                (for [kind (keys v4-props)]
                  [kind (str "images/visual_v4/props/" (name kind) "_0.png")])
                (for [kind ridge-kinds] [kind (if v5/enabled? (v5/path kind 0) (v41-path (str (name kind) "_0")))])
                (when v5/enabled? (for [kind (keys v5/props)] [kind (v5/path kind 0)]))
                (when v6/enabled? [[:frost-pine (v6/path "frost-pine")]
                                   [:marsh-hamlet (v6/path "marsh-hamlet")]]))))

(defn load-image [path]
  (or (ImageIO/read (io/file path))
      (throw (ex-info "Cannot load image" {:path path}))))

(defn- load-resource-image [path]
  (or (when-let [url (io/resource path)] (ImageIO/read url))
      (throw (ex-info "Cannot load image resource" {:path path}))))

(defn scale-image [^BufferedImage source max-width max-height]
  (let [scale (double (min (/ max-width (.getWidth source)) (/ max-height (.getHeight source))))
        width (max 1 (int (Math/round (* scale (.getWidth source)))))
        height (max 1 (int (Math/round (* scale (.getHeight source)))))
        result (BufferedImage. width height BufferedImage/TYPE_INT_ARGB)
        graphics (.createGraphics result)]
    (try
      (.setRenderingHint graphics RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
      (.drawImage graphics source 0 0 width height nil)
      (finally (.dispose graphics)))
    result))

(defn- graphic [cells width height]
  {:visual-cells [cells cells] :pixel-size [width height]})

;; The visual envelope and image scale belong to the renderer. Game cells
;; are determined by the world and the building catalog.
(def graphic-specs
  (into {:tree (graphic 2 112 112), :tree-small (graphic 2 100 100)
   :tree-tall (graphic 2 128 128)
   :broadleaf-tree (graphic 2 122 122), :autumn-tree (graphic 2 116 116)
   :dead-tree (graphic 2 108 108)
   :stone (graphic 1 54 54), :stone-alt (graphic 2 95 95)
   :house (graphic 3 172 172), :built-house (graphic 3 172 172)
   :blue-house (graphic 3 172 172), :red-house (graphic 3 172 172)
   :fence (graphic 1 tile-size tile-size), :wooden-fence (graphic 1 tile-size tile-size)
   :bush (graphic 1 64 64), :berry-bush (graphic 1 64 64)
   :mushroom-red (graphic 1 44 44), :mushroom-green (graphic 1 44 44)
   :mushroom-group (graphic 1 47 47), :stump (graphic 1 50 50)
   :fallen-tree (graphic 2 85 85), :fern (graphic 1 52 52), :marsh-fern (graphic 1 52 52), :reeds (graphic 1 62 62)
   :tall-grass (graphic 1 48 48), :white-flowers (graphic 1 48 48)
   :yellow-flowers (graphic 1 48 48), :blue-flowers (graphic 1 48 48)
   :shore-rocks (graphic 1 48 48), :sign (graphic 1 56 56)
   :large-boulder (graphic 2 128 128), :mossy-rock (graphic 2 96 96)
   :mountain (graphic 4 256 256), :snow-mountain (graphic 4 256 256)
   :rock-peak (graphic 3 192 192), :cliff (graphic 3 192 192)
   :cave (graphic 2 128 128), :gold-ore (graphic 2 92 92), :iron-ore (graphic 2 92 92)
   :crystals (graphic 2 125 125), :cactus (graphic 2 108 108)
   :flowering-cactus (graphic 2 108 108), :dry-bush (graphic 1 53 53)
   :bones (graphic 1 56 56), :sand-boulders (graphic 2 128 128)
   :sand-rocks (graphic 3 192 192), :palm (graphic 3 150 150)
   :mine (graphic 2 128 128), :tent (graphic 2 128 128), :watchtower (graphic 3 168 168)
   :sawmill (graphic 3 168 168), :well (graphic 2 98 98), :gate (graphic 2 100 100)
   :blue-flag (graphic 1 58 58), :red-flag (graphic 1 58 58)
   :log-bundle (graphic 1 62 62), :stone-pile (graphic 1 52 52), :barrel (graphic 1 54 54)
   :crate (graphic 1 53 53), :chest (graphic 1 53 53), :campfire (graphic 1 57 57)}
        (concat (for [[kind size] v4-props]
                  [kind (graphic (if (> size tile-size) 2 1) size size)])
                (when v6/enabled? [[:frost-pine (graphic 2 128 128)]
                                   [:marsh-hamlet (graphic 4 232 174)]])
                (for [kind ridge-kinds] [kind (if v5/enabled? (graphic 6 384 300) (graphic 4 256 256))])
                (when v5/enabled?
                  (for [kind (keys v5/props)]
                    [kind (if (v5/ground-props kind)
                            (graphic 4 224 96)
                            (graphic 3 192 128))])))))

(def visual-culling-margin (if v5/enabled? 6 4)) ; Maximum supported visual span in either axis.

(defn- size-sprite [kind ^BufferedImage image]
  (let [{[width height] :pixel-size [cells-x cells-y] :visual-cells factor :scale :or {factor 1}}
        (graphic-specs kind)
        native-width (.getWidth image)
        native-height (.getHeight image)
        limit-x (min width (* cells-x tile-size) (* factor native-width))
        limit-y (min height (* cells-y tile-size) (* factor native-height))]
    (if (= [limit-x limit-y] [native-width native-height])
      image
      (scale-image image limit-x limit-y))))

(def ^:private base-sprites
  (into {} (map (fn [[kind path]] [kind (size-sprite kind (load-resource-image path))]) sprite-paths)))

(def fence-image (:wooden-fence base-sprites))

(defn- connected-fence-image [mask]
  (if (zero? mask) fence-image
    (let [image (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_ARGB)
          g (.createGraphics image)]
      (try
        (doseq [[bit rectangles] [[1 [[25 0 8 32] [39 0 8 32]]]
                                  [2 [[32 25 32 8] [32 39 32 8]]]
                                  [4 [[25 32 8 32] [39 32 8 32]]]
                                  [8 [[0 25 32 8] [0 39 32 8]]]]
                :when (pos? (bit-and mask bit)) [x y w h] rectangles]
          (.setColor g (Color. 78 49 28)) (.fillRect g x y w h)
          (.setColor g (Color. 170 124 67)) (.fillRect g (+ x 2) (+ y 2) (- w 4) (- h 4)))
        (.drawImage g ^BufferedImage fence-image 0 0 nil)
        (finally (.dispose g))) image)))

(def fence-images (into {} (for [mask (range 16)] [mask (connected-fence-image mask)])))

(defn fence-connections [objects [x y]]
  (reduce + (for [[bit dx dy] [[1 0 -1] [2 1 0] [4 0 1] [8 -1 0]]
                  :let [cell [(+ x dx) (+ y dy)]
                        object (get objects cell)]
                  :when (or (and (buildings/building? object) (= :fence (:kind object)))
                            (and config/architecture-integrated?
                                 (= :watchtower (:kind (:building (buildings/target-at objects cell))))))]
              bit)))

(def sprites (assoc base-sprites :fence fence-image :built-house (:house base-sprites)))

(def decorations layout/decorations)
(def road? layout/road?)

(defn- v4-path [folder file]
  (str "images/visual_v4/" (name folder) "/" file ".png"))

(def ^:private prop-variants
  (into {} (for [kind (concat (keys v4-props) ridge-kinds (when v5/enabled? (keys v5/props)))]
             [kind (mapv #(let [file (str (name kind) "_" %)
                                path (cond
                                       (and v5/enabled? (or (ridge-kinds kind) (v5/props kind))) (v5/path kind %)
                                       (ridge-kinds kind) (v41-path file)
                                       :else (v4-path :props file))]
                            (size-sprite kind (load-resource-image path))) (range (get v5/props kind 4)))])))

(def ^:private terrain-assets
  (into (into {} (for [kind [:duff :mud :dune :scree :packed]]
                   [kind (mapv #(load-resource-image (v41-path (str (name kind) "_" %))) (range 4))]))
        (for [[folder kinds count] [[:terrain [:grass :flowering_grass :rocky_ground :sand :desert :snow :swamp] 7]
                                      [:water [:river :lake :shallow_water] 5]]
                 kind kinds]
             [kind (mapv #(load-resource-image (v4-path folder (str (name kind) "_" %))) (range count))])))

(def ^:private terrain-v5
  (when v5/enabled?
    (into {} (for [kind v5/terrain]
               [kind (mapv #(load-resource-image (v5/path kind %)) (range 6))]))))

(def ^:private road-assets
  (into {} (for [kind [:dirt :forest :mountain :sand :stone]]
             [kind (mapv #(load-resource-image (v4-path :roads (str (name kind) "_" %))) (range 16))])))

(def ^:private settlement-surface
  (memoize
   (fn [[cx cy] material mask stone-mask]
     (let [tile (BufferedImage. 64 64 BufferedImage/TYPE_INT_ARGB_PRE)
           linked? #(pos? (bit-and %1 %2))]
       (doseq [y (range 64) x (range 64)
               :let [gx (+ (* cx 64) x) gy (+ (* cy 64) y)
                     grain (mod (hash [(quot gx 2) (quot gy 2)]) 17)
                     lateral (Math/sin (* gy 0.14))
                     vertical (Math/sin (* gx 0.14))
                     path (min (Math/hypot (- x 32.0) (- y 32.0))
                               (if (linked? mask (if (< x 32) 8 2))
                                 (abs (- y 32.0 (* 2.0 vertical))) 64)
                               (if (linked? mask (if (< y 32) 1 4))
                                 (abs (- x 32.0 (* 2.0 lateral))) 64))
                     borders (min (if (linked? stone-mask 8) 64 x)
                                  (if (linked? stone-mask 2) 64 (- 63 x))
                                  (if (linked? stone-mask 1) 64 y)
                                  (if (linked? stone-mask 4) 64 (- 63 y)))
                     coverage (case material
                                :stone (max (- borders 4 (* 3.0 (+ lateral vertical))) (- 10 path))
                                :avenue (max (- borders 12 (* 2.0 (+ lateral vertical))) (- 17 path))
                                (- 9 path))
                     alpha (int (min 218 (max 0 (* 36 (+ coverage (/ grain 10.0))))))
                     row (quot gy 7)
                     block-x (+ gx (if (odd? row) 4 0))
                     mortar? (or (zero? (mod gy 7)) (zero? (mod block-x 9)))
                     tone (+ (- grain 8)
                             (if (= material :stone)
                               (+ (if mortar? -13 0) (- (mod (hash [(quot block-x 9) row]) 13) 6))
                               0))
                     [r g b] (if (= material :stone) [115 107 85] [103 86 58])]
               :when (pos? alpha)]
         (.setRGB tile x y (unchecked-int (bit-or (bit-shift-left alpha 24)
                                                  (bit-shift-left (+ r tone) 16)
                                                  (bit-shift-left (+ g tone) 8)
                                                  (+ b tone)))))
       tile))))

(defn- sample-tile [terrain position]
  (let [images (or (get terrain-v5 terrain) (terrain-assets terrain))]
    (nth images (mod (hash [config/world-seed position terrain]) (count images)))))

(def ^:private composition-image
  (memoize #(load-resource-image (v6/path %))))

(defn- water-region-weight [kind x y]
  (let [[cx cy radius-x radius-y] (if (= kind :mire-water) [67 55 9.2 10.7] [24.1 68.8 6.1 4.7])
        dx (/ (- x cx) radius-x)
        dy (/ (- y cy) radius-y)
        radius (+ (* dx dx) (* dy dy))
        shoreline (* 0.10 (Math/sin (+ (* x 1.4) (* y 1.8))))]
    (max 0.0 (min 1.0 (* 2.5 (+ 1.20 shoreline (- radius)))))))

(defn- regional-water [[x y :as p]]
  (when v6/enabled?
    (cond
      (pos? (water-region-weight :mire-water (+ x 0.5) (+ y 0.5))) :mire-water
      (or (= :snow (landscape/biome p))
          (pos? (water-region-weight :ice-water (+ x 0.5) (+ y 0.5)))) :ice-water)))

(defn- wet-image [[x y :as p]]
  (let [main? (< (abs (- (+ x 0.5) (landscape/river-center (+ y 0.5)))) 3.0)
        ;; The first four lake variations share the same deep-water border.
        ;; Lily pads stay off the main channel.
        variants (terrain-assets :lake)
        index (mod (hash [config/world-seed p :water]) (if main? 4 5))]
    (if (and v5/enabled? (not= 4 index))
      (sample-tile :depth p)
      (nth variants index))))

(defn- ground-texture-at [p]
  (let [kind (landscape/terrain p)
        patch (landscape/variation :ground p)]
    (cond
      (some (fn [[x y]] (< (+ (abs (- x (first p))) (abs (- y (second p)))) 3))
            landscape/camps) :packed
      (and (not v5/enabled?) (= kind :grass) (layout/forest? p) (> patch 0.52)) :duff
      (and (= kind :grass) (= :plains (landscape/biome p)) (> patch 0.61)) :flowering_grass
      (and (not v5/enabled?) (= kind :rocky_ground) (> patch 0.49)) :scree
      (and (not v5/enabled?) (= kind :desert) (> patch 0.46)) :dune
      (and (not v5/enabled?) (= kind :swamp) (> patch 0.41)) :mud
      :else kind)))

(def ^:private ground-texture (memoize ground-texture-at))

(defn- blend-mask [[nw ne se sw] u v]
  (+ (* (- 1 u) (- 1 v) nw) (* u (- 1 v) ne) (* u v se) (* (- 1 u) v sw)))

(defn- mix-ground-rgb [a b weight]
  (reduce (fn [rgb shift]
            (let [from (bit-and 255 (unsigned-bit-shift-right a shift))
                  to (bit-and 255 (unsigned-bit-shift-right b shift))
                  value (+ from (quot (* (- to from) weight) 8))]
              (bit-or rgb (bit-shift-left value shift))))
          0 [16 8 0]))

(def ^:private detailed-ground
  (memoize
   (fn [[x y :as p]]
     (let [kind (ground-texture p)
           detail (case kind
                    :desert :dune
                    :rocky_ground :shale
                    :swamp :bog
                    :grass (when (layout/forest? p) :litter)
                    nil)
           ^BufferedImage base (sample-tile kind p)]
       (if-not (and v5/enabled? detail)
         base
         (let [^BufferedImage alternate (sample-tile detail p)
               image (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_RGB)
               corners (mapv #(landscape/variation :ground %) [p [(inc x) y] [(inc x) (inc y)] [x (inc y)]])]
           (doseq [u (range 0 tile-size 2) v (range 0 tile-size 2)
                   :let [weight (int (max 0 (min 8 (* 32 (- (blend-mask corners (/ u (double tile-size)) (/ v (double tile-size))) 0.36)))))
                         color (mix-ground-rgb (.getRGB base u v) (.getRGB alternate u v) weight)]
                   du [0 1] dv [0 1]]
             (.setRGB image (+ u du) (+ v dv) color))
           image))))))

(defn- regional-water-texture [[x y :as p] kind ^BufferedImage base ^BufferedImage regional]
  (if (and (= :ice-water kind) (= :snow (landscape/biome p)))
    regional
    (let [out (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_RGB)]
      (doseq [u (range 0 tile-size 2) v (range 0 tile-size 2)
              :let [weight (int (+ 0.5 (* 8 (water-region-weight kind (+ x (/ u (double tile-size)))
                                                                   (+ y (/ v (double tile-size)))))))
                    rgb (mix-ground-rgb (.getRGB base u v) (.getRGB regional u v) weight)]
              du [0 1] dv [0 1]]
        (.setRGB out (+ u du) (+ v dv) rgb))
      out)))

(defn- ice-tile [p]
  (let [variant (mod (hash p) 6)]
    (composition-image (if (zero? variant) "ice-water" (str "ice-water_" variant)))))

(defn- terrain-at [[x y :as p]]
  (let [mask (landscape/shore-masks p)
        land (detailed-ground p)
        water-kind (regional-water p)
        wet (if (and water-kind (not= [1 1 1 1] mask))
              (regional-water-texture p water-kind (wet-image p)
                                      (if (= :ice-water water-kind)
                                        (ice-tile p)
                                        (composition-image (if (zero? (mod (hash p) 9))
                                                             "mire-pads" "mire-water"))))
              (wet-image p))
        center-wet? (landscape/wet-cells p)
        texture (ground-texture p)
        edge? (some #(not= (ground-texture %) texture) (layout/neighbors p))]
    (cond
      (= [0 0 0 0] mask) wet
      (and (= [1 1 1 1] mask) (not center-wet?) (not edge?)) land
      :else
      (let [image (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_RGB)
            bank (sample-tile (case (landscape/biome p)
                                :mountains :rocky_ground :snow :rocky_ground
                                :swamp :swamp :sand) p)
            shallow-base (sample-tile (if v5/enabled? :lagoon :shallow_water) p)
            shallow (if water-kind
                      (regional-water-texture p water-kind shallow-base
                                              (if (= :ice-water water-kind) (ice-tile p)
                                                  (composition-image "mire-shallows")))
                      shallow-base)
            adjacent (mapv detailed-ground [[(dec x) y] [(inc x) y] [x (dec y)] [x (inc y)]])]
        (doseq [v (range 0 tile-size 2) u (range 0 tile-size 2)
                :let [tx (/ (+ 1.0 u) tile-size)
                      ty (/ (+ 1.0 v) tile-size)
                      edge-distance (min tx ty (- 1 tx) (- 1 ty))
                      wobble (* 0.055 (Math/sin (+ (* 0.23 (+ u (* x tile-size)))
                                                  (* 0.17 (+ v (* y tile-size))))))
                      dry (+ (blend-mask mask tx ty) wobble
                             (if (and center-wet? (= [1 1 1 1] mask))
                               (- (* 0.74 (Math/pow (* 16 tx (- 1 tx) ty (- 1 ty)) 2))) 0))
                      edge-index (cond (= edge-distance tx) 0 (= edge-distance (- 1 tx)) 1
                                       (= edge-distance ty) 2 :else 3)
                      ^BufferedImage source (cond (< dry 0.29) wet (< dry 0.48) shallow
                                                  (< dry 0.60) bank :else land)
                      base (.getRGB source u v)
                      other ^BufferedImage (adjacent edge-index)
                      width (+ (if v5/enabled? 0.26 0.17) (* 0.7 wobble))
                      weight (if (< edge-distance width)
                               (int (+ 0.5 (* 4.0 (- 1.0 (/ edge-distance width))))) 0)
                      color (if (and edge? (= source land) (> weight 0))
                              (mix-ground-rgb base (.getRGB other u v) weight) base)]
                dv [0 1] du [0 1]]
          (.setRGB image (+ u du) (+ v dv) color))
        image))))

(def ^:private cached-terrain (memoize terrain-at))

(defn- road-mask [[x y :as p]]
  (reduce + (map-indexed (fn [index cell] (if (layout/road-link? p cell) (bit-shift-left 1 index) 0))
                         [[x (dec y)] [(inc x) y] [x (inc y)] [(dec x) y]])))

(defn- road-image [p]
  (if v5/enabled?
    (road-art/image p)
    (when (and (layout/road-cells p) (not (landscape/wet-cells p)))
      (get-in road-assets [(layout/road-material p) (road-mask p)]))))

(def ^:private dry-wash
  (memoize
   (fn [[x y :as p]]
     (when (and (<= 77 x 98) (<= 83 y 94) (= :desert (landscape/biome p))
                (not (landscape/wet-cells p)))
       (let [image (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_ARGB)
             ^BufferedImage texture (sample-tile :wash p)
             [ox oy] [(* x tile-size) (* y tile-size)]]
         (doseq [u (range 0 tile-size 2)
                 :let [world-x (/ (+ ox u) (double tile-size))
                       t (/ (- world-x 77.0) 22.0)
                       center (+ 88.5 (* 2.9 (Math/sin (+ 0.7 (* t 6.4)))) (* t 3.1))
                       channel-width (* (+ 0.27 (* 0.22 (Math/sin (* 13 t))))
                                        (Math/sin (* Math/PI t)))]
                 v (range 0 tile-size 2)
                 :let [world-y (/ (+ oy v) (double tile-size))
                       distance (abs (- world-y center))
                       alpha (int (min 240 (* 430 (- channel-width distance))))]
                 :when (pos? alpha)
                 du [0 1] dv [0 1]]
           (.setRGB image (+ u du) (+ v dv)
                    (unchecked-int (bit-or (bit-shift-left alpha 24)
                                           (bit-and 0xffffff (.getRGB texture u v))))))
         image)))))

(defn draw-terrain-tiles! [graphics camera]
  (doseq [[x y :as p] (visible-cells camera 0)]
    (.drawImage graphics ^BufferedImage (cached-terrain p) (* x tile-size) (* y tile-size) nil)
    (when-let [image (when v5/enabled? (dry-wash p))]
      (.drawImage graphics ^BufferedImage image (* x tile-size) (* y tile-size) nil))
    (when-let [image (when (or (not (mountain/route-cells p)) (= p mountain/entrance))
                       (road-image p))]
      (.drawImage graphics ^BufferedImage image (* x tile-size) (* y tile-size) nil))))


(def terrain-chunk-cells 10)
(defn- chunk-overlaps? [x y [left top right bottom]]
  (let [cx (* x terrain-chunk-cells)
        cy (* y terrain-chunk-cells)]
    (and (< cx right) (< left (+ cx terrain-chunk-cells))
         (< cy bottom) (< top (+ cy terrain-chunk-cells)))))

(defn- mountain-ground-chunk? [x y]
  (let [[ox oy] (:origin mountain/model)
        [w h] (:size mountain/model)]
    (chunk-overlaps? x y [ox oy (+ ox w) (+ oy h)])))

(defn- canyon-ground-chunk? [x y]
  (and canyon/enabled? (chunk-overlaps? x y [73 64 100 100])))

(def ^:private lake-ground-chunk?
  (memoize (fn [x y]
             (and (chunk-overlaps? x y lake/bounds)
                  (let [left (* x terrain-chunk-cells)
                        top (* y terrain-chunk-cells)]
                    (some lake/affected-cell?
                          (for [cy (range top (+ top terrain-chunk-cells))
                                cx (range left (+ left terrain-chunk-cells))]
                            [cx cy])))))))

(defn owns-ground-chunk? [x y]
  (cond
    lake/enabled? (or (lake-ground-chunk? x y) (canyon-ground-chunk? x y))
    (#{"6_3" "6_3_1"} mountain/art-version) (mountain-ground-chunk? x y)
    :else true))

(defn terrain-chunk-path
  ([x y] (terrain-chunk-path :terrain x y))
  ([layer x y]
   (let [root (cond
                (not mountain/enabled?) "images/visual_v6/"
                (= layer :terrain) "images/visual_v6_1/"
                (and (= layer :ground) (canyon-ground-chunk? x y)) canyon/image-root
                (and lake/enabled? (lake-ground-chunk? x y)) "images/visual_v6_3_2/"
                (and lake/enabled? (mountain-ground-chunk? x y)) mountain/image-root
                (and (= layer :ground) (not (owns-ground-chunk? x y))) "images/visual_v6_2/"
                :else mountain/image-root)]
     (str root (name layer) "/" config/world-seed "/" x "_" y ".png"))))

(def ^:private terrain-chunks (LinkedHashMap. 48 0.75 true))
(def ^:private chunk-limit 36)

(defn- terrain-chunk [layer x y]
  (locking terrain-chunks
    (let [key [layer x y]]
      (if (.containsKey terrain-chunks key)
        (.get terrain-chunks key)
        (let [image (when-let [url (io/resource (terrain-chunk-path layer x y))]
                      (ImageIO/read url))]
          (.put terrain-chunks key image)
          (when (> (.size terrain-chunks) chunk-limit)
            (.remove terrain-chunks (first (.keySet terrain-chunks))))
          image)))))

(def ^:private baked-terrain?
  (delay (and v6/enabled? (some? (io/resource (terrain-chunk-path 0 0))))))

(def ^:private road-mask-image
  (delay (when v6/enabled? (terrain-chunk :terrain "roads" "mask"))))

(defn- draw-chunks! [graphics {:keys [x y width height]} layer draw-missing!]
  (let [span (* terrain-chunk-cells tile-size)]
    (doseq [cy (range (quot y span) (inc (quot (+ y height -1) span)))
            cx (range (quot x span) (inc (quot (+ x width -1) span)))
            :let [ox (* cx span) oy (* cy span)]]
      (if-let [^BufferedImage image (terrain-chunk layer cx cy)]
        (.drawImage graphics image ox oy nil)
        (draw-missing! graphics {:x ox :y oy :width span :height span})))))

(defn- draw-terrain! [graphics camera]
  (if @baked-terrain?
    (draw-chunks! graphics camera :terrain draw-terrain-tiles!)
    (draw-terrain-tiles! graphics camera)))

(def grass-patterns
  {:short ["   m l   " " l ml m  " " mdmdmdm " "  dmmdm  " "   ddd   "]
   :tall ["    l    " " l  m    " " m  m l  " " md m m  " "  mmm m l"
          "l dmmdm m" "m  mmmmmd" " d dmmdm " "   dddd  "]
   :clump ["  l    l    " "  m l  m  l " "l mdm lmd m " "m mmm mmmmd "
           " mdmmmdmmmdm" "  dmmdmmmd  " "   ddddd    "]})

(defn- make-grass-sprite [rows]
  (let [width (apply max (map count rows)) height (count rows)
        image (BufferedImage. width height BufferedImage/TYPE_INT_ARGB)
        colors {\d (Color. 55 98 39) \m (Color. 91 130 49) \l (Color. 144 167 76)}]
    (doseq [[y row] (map-indexed vector rows) [x pixel] (map-indexed vector row)
            :let [color (colors pixel)] :when color]
      (.setRGB image x y (.getRGB ^Color color)))
    (scale-image image (* 2 width) (* 2 height))))

(def grass-sprites (into {} (for [[kind rows] grass-patterns] [kind (make-grass-sprite rows)])))

(defn grass-for-cell
  "Pure client-side decoration, independent of world state and generation order."
  [[x y :as position]]
  (if (or (not (config/in-bounds? position)) (layout/house-clearance? position)
          (not= :grass (landscape/terrain position))
          (not= [1 1 1 1] (landscape/shore-masks position))) []
    (let [random (java.util.Random. (long (+ config/world-seed 734111 (* x 73856093) (* y 19349663))))
          ^BufferedImage road-mask @road-mask-image
          on-road? (fn [px py]
                     (if road-mask
                       (and (<= 0 px (dec world-pixel-width)) (<= 0 py (dec world-pixel-height))
                            (pos? (.getSample (.getRaster road-mask) (quot px 2) (quot py 2) 0)))
                       (when-let [^BufferedImage image (road-image [(quot px tile-size) (quot py tile-size)])]
                         (neg? (.getRGB image (mod px tile-size) (mod py tile-size))))))
          density (cond (layout/clearing? position) 0.92 (layout/forest? position) 0.44 :else 0.67)]
      (vec
       (for [_ (range 9)
             :let [foot-x (+ (* x tile-size) 12 (.nextInt random 41))
                   foot-y (+ (* y tile-size) 18 (.nextInt random 41))
                   inside? (boolean (on-road? foot-x foot-y))
                   edge? (some #(not= inside? (boolean (on-road? (+ foot-x (first %)) (+ foot-y (second %)))))
                               [[-9 0] [9 0] [0 -9] [0 9]])
                   chance (cond (and inside? edge?) 0.07 inside? 0.004 edge? 0.96 :else density)
                   roll (.nextDouble random)
                   variant (.nextInt random 4)
                   kind (if inside? :short (case variant 0 :tall 1 :clump :short))
                   image ^BufferedImage (grass-sprites kind)]
             :when (< roll chance)]
         {:kind kind :cell position :x (- foot-x (quot (.getWidth image) 2))
          :y (- foot-y (.getHeight image)) :width (.getWidth image) :height (.getHeight image)
          :on-dirt? inside? :edge? (boolean edge?)})))))

;; Ограниченный числом клеток мира кэш; камера запрашивает только видимые клетки.
(def cached-grass-for-cell (memoize grass-for-cell))

(defn visible-grass [objects camera]
  (let [occupied (into #{} (mapcat (fn [p] (when-let [o (objects p)] (buildings/cells p o))))
                       (visible-cells camera visual-culling-margin))]
   (for [position (visible-cells camera 0)
        :when (not (occupied position))
        patch (cached-grass-for-cell position)
        :when (intersects? camera patch)] patch)))

(defn- draw-grass! [graphics objects camera]
  (doseq [{:keys [kind x y]} (visible-grass objects camera)]
    (.drawImage graphics ^BufferedImage (grass-sprites kind) (int x) (int y) nil)))

(defn sprite-kind [[x y] object]
  (let [alternate? (odd? (+ x y))
        biome (landscape/biome [x y])
        variant (mod (+ (* x 17) (* y 31)) 7)]
    (case object
      :tree (case biome
              :conifer (nth [:tree :tree-tall :tree :tree-tall :tree-small :tree :tree-tall] variant)
              :deciduous (nth [:tree-small :broadleaf-tree :broadleaf-tree :autumn-tree :dead-tree
                               :tree-small :broadleaf-tree] variant)
              (nth [:tree-small :tree-small :broadleaf-tree :autumn-tree :dead-tree :tree :tree-tall] variant))
      :stone (cond (and (= :swamp biome) alternate?) :mossy-rock
                   alternate? :stone-alt
                   :else :stone)
      object)))

(defn- place-image [position kind ^BufferedImage image foot-x foot-y clamp?]
  (let [width (.getWidth image)
        height (.getHeight image)
        left (int (- foot-x (quot width 2)))
        top (- foot-y height)
        x (if clamp? (max 0 (min left (- world-pixel-width width))) left)
        y (if clamp? (max 0 (min top (- world-pixel-height height))) top)]
    {:position position :kind kind :image image :x x :y y
     :width width :height height :foot-y (+ y height)
     :visual-cells (:visual-cells (graphic-specs kind))}))

(defn- architecture-placement
  [position entry kind width height foot-x foot-y clamp?]
  (when config/architecture-integrated?
    (when-let [{:keys [model anchor ^BufferedImage image]}
               (architecture/visual position entry (* width tile-size) (* height tile-size))]
      (let [[ax ay] anchor
            w (.getWidth image)
            h (.getHeight image)
            fit (fn [v limit] (if clamp? (max 0 (min v limit)) v))
            x (fit (- foot-x ax) (- world-pixel-width w))
            y (fit (- foot-y ay) (- world-pixel-height h))]
        {:position position :kind kind :architecture-model model :image image :x x :y y
         :width w :height h :foot-y (+ y ay) :natural? (not= kind :fence)
         :visual-cells (:visual-cells (graphic-specs kind))}))))

(def ^:private tree-ages
  (when v5/enabled?
    (into {} (for [kind [:tree :tree-tall :tree-small :broadleaf-tree :autumn-tree]
                   :let [^BufferedImage image (sprites kind)]]
               [kind (mapv #(scale-image image (* % (.getWidth image)) (* % (.getHeight image)))
                           [0.78 0.9 1 1.08 1.19])]))))

(defn- place-sprite [[x y :as position] kind resource-tree?]
  (let [[landmark width height composition] (landscape/landmarks position)
        [width height] (cond
                         (= landmark kind) [width height]
                         (and (= :house kind) (layout/house-positions position)) [2 1]
                         :else [1 1])]
    (cond-> (or (when (and (not composition) (#{:house :sawmill :watchtower :mine} kind))
                  (architecture-placement position {:kind kind} kind width height
                                          (+ (* x tile-size) (quot (* width tile-size) 2))
                                          (- (* (+ y height) tile-size) 8) true))
                (place-image position kind (if (and composition (= kind landmark))
                                  (composition-image composition)
                                  (if-let [variants (prop-variants kind)]
                                  (nth variants (mod (hash position) (count variants)))
                                  (if (and v5/enabled? resource-tree? (tree-ages kind))
                                    (get (tree-ages kind) (mod (hash position) 5))
                                    (sprites kind))))
                 (+ (* x tile-size) (quot (* width tile-size) 2))
                 (- (* (+ y height) tile-size) 8)
                 true))
      (and config/forest-integrated? resource-tree?) (assoc :resource-tree? true))))

(defn sprite-placement [position kind]
  (place-sprite position kind false))

(declare contact-shadow)

(defn- settlement-placement [{:keys [model cell size scale wall decorative? gate?]}]
  (let [[cx cy] cell
        [span depth] size
        {:keys [^BufferedImage image anchor]}
        (cond gate? (architecture/open-gate model)
              wall (architecture/town-wall wall)
              :else (architecture/town-building model (* span tile-size) (* depth tile-size) scale))
        [ax ay] anchor
        foot-x (+ (* cx tile-size) (quot (* (if gate? 1 span) tile-size) 2))
        foot-y (- (* (+ cy depth) tile-size) (if (or wall gate?) 29 8))
        width (.getWidth image)
        height (.getHeight image)
        x (- foot-x ax)
        shadow-width (max 14 (quot width 2))]
    (cond-> {:position cell :kind :settlement-architecture :architecture-model model
             :image image :x x :y (- foot-y ay) :foot-y foot-y
             :width width :height height :building? (not decorative?) :natural? true}
      (not decorative?) (assoc :ground-shadow? true
                               :forest-shadow {:image (contact-shadow shadow-width)
                                               :x (+ x (quot (- width shadow-width) 2))
                                               :y (- foot-y 15)}))))

(defn- visual-cells-touched [{:keys [x y width height]}]
  (for [cx (range (quot x tile-size) (inc (quot (+ x width -1) tile-size)))
        cy (range (quot y tile-size) (inc (quot (+ y height -1) tile-size)))]
    [cx cy]))

(defn- scenery-placement [position kind occupied]
  (when (sprites kind)
    (let [placement (sprite-placement position kind)]
      (when-not (some #(or (occupied %) (buildings/protected-cells %))
                      (visual-cells-touched placement))
        placement))))

(def default-scenery
  (let [occupied (buildings/occupied-cells layout/initial-objects)
        sites [[:north-rocks :large-boulder] [:east-rocks :large-boulder]
               [:south-rocks :large-boulder] [:east-forest :tree]
               [:southwest-forest :tree-small]]]
    (:scenery
     (reduce (fn [{:keys [blocked] :as state} [zone kind]]
               (let [[x y] (layout/zone-anchors zone)
                     candidates (sort-by (fn [[cx cy]] [(+ (abs (- cx x)) (abs (- cy y))) cx cy])
                                         (for [cx (range (- x 5) (+ x 6))
                                               cy (range (- y 5) (+ y 6))
                                               :when (config/in-bounds? [cx cy])]
                                           [cx cy]))]
                 (if-let [placement (some #(scenery-placement % kind blocked) candidates)]
                   (-> state
                       (assoc-in [:scenery (:position placement)] kind)
                       (update :blocked into (visual-cells-touched placement)))
                   state)))
             {:scenery {} :blocked occupied}
             sites))))

(def game-scenery
  (cond-> default-scenery
    relief/main-world-options (assoc :terrain-relief relief/main-world-options)
    forest/world-options (into forest/world-options)
    config/world-v7?
    (assoc :world-art true :water-study :world :water-revision :world)
    layout/mountain-region (-> (assoc-in [:terrain-relief :scene] :canyon) (assoc :regional-mountain? true))
    layout/canyon-region (-> (dissoc :terrain-relief) (assoc :canyon-system? true))
    config/terrain-polish? (assoc :biome-polish? true)
    southern/enabled? (assoc :southern-art true)))

(defn building-placement
  ([position entry] (building-placement position entry true))
  ([position entry clamp?]
   (let [[x y] position [width height] (get-in buildings/catalog [(:kind entry) :size])
        kind (if (= :house (:kind entry)) :built-house (:kind entry))
        image (case kind
                :fence (get fence-images (:connections entry 0))
                :built-house (sprites (case (:team entry) :blue :blue-house :red :red-house :built-house))
                (sprites kind))
        foot-x (+ (* x tile-size) (quot (* width tile-size) 2))
        on-platform? (some #((:platform %) position)
                           (concat (:stairs layout/mountain-region) (:stairs layout/canyon-region)))
        foot-y (- (* (+ y height) tile-size) 8 (if on-platform? (layout/surface-lift position) 0))]
    (assoc (or (architecture-placement position entry kind width height foot-x
                                       (if (= :fence kind) (- foot-y 24) foot-y) clamp?)
               (place-image position kind image foot-x foot-y clamp?))
           :building? (not= kind :fence) :on-platform? (boolean on-platform?)
           :damage-tier (effects/damage-tier entry)))))

(defn- nearby-ridges [camera]
  (for [[[x y :as p] [_ width height]] v6/ridges
        :let [foot-y (- (* (+ y height) tile-size) 8)]
        :when (and (landscape/landmarks p)
                   (intersects? camera {:x (* x tile-size) :y (- foot-y 520)
                                   :width (* width tile-size) :height 520}))]
    p))

(def ^:private mountain-front-image
  (memoize #(load-resource-image (str mountain/image-root (name %) ".png"))))

(defn- mountain-front [camera]
  (when mountain/redesigned?
    (let [[ox oy] (map #(* tile-size %) (:origin mountain/model))]
      (for [{:keys [x y foot-y asset] :as part} (:front mountain/art)
            :let [placement (assoc part :x (+ ox x) :y (+ oy y) :foot-y (+ oy foot-y))]
            :when (and (intersects? camera placement)
                       (or (not layout/mountain-region) (= :mountain-camp (:kind part))))]
        (assoc placement :image (mountain-front-image asset))))))

(def ^:private mountain-system-bounds
  (delay (edn/read-string
          (slurp (io/resource "images/mountain_visual_v3_1/bounds.edn")))))

(def ^:private mountain-system-image
  (memoize (fn [id [left top right bottom]]
             (let [^BufferedImage source (load-resource-image (str "images/mountain_visual_v3_1/" id ".png"))
                   w (- right left) h (- bottom top)]
               (scale-image (.getSubimage source left top w h) (* 2 w) (* 2 h))))))

(defn- mountain-system-front [camera]
  (when mountain-system/enabled?
    (for [{:keys [id anchor model walls]} layout/mountain-sites
          :let [[cx cy] anchor
                ox (- (+ (* cx tile-size) 32) (* 2 (:anchor-x model)))
                oy (- (+ (* cy tile-size) 32) (* 2 (:anchor-y model)))
                depth (* tile-size (inc (reduce max cy (map second walls))))
                [rock ground] (get @mountain-system-bounds id)]
          [asset kind foot-y [l t r b :as bounds]] [[id :relief-rock depth rock]
                                                     [(str id "-ground") :mountain-system-ground -1 ground]]
          :let [layer {:kind kind :foot-y foot-y :natural? true :local-occlusion? (= kind :relief-rock)
                       :x (+ ox (* 2 l)) :y (+ oy (* 2 t))
                       :width (* 2 (- r l)) :height (* 2 (- b t))}]
          :when (intersects? camera layer)]
      (assoc layer :image (mountain-system-image asset bounds)))))

(def ^:private mountain-addition-bounds
  (delay (edn/read-string (slurp (io/resource (str mountain-system/additions-root "bounds.edn"))))))

(def ^:private mountain-addition-image
  (memoize (fn [id [l t r b]]
             (let [^BufferedImage image (load-resource-image (str mountain-system/additions-root id ".png"))
                   w (- r l) h (- b t)]
               (scale-image (.getSubimage image l t w h) (* 2 w) (* 2 h))))))

(defn mountain-addition-layer [[id [cx cy]]]
  (let [{:keys [anchor-x anchor-y]} (get @mountain-system/additions id)
        [l t r b :as bounds] (first (get @mountain-addition-bounds id))]
    {:kind :relief-rock :natural? true :local-occlusion? true :foot-y 6401
     :x (- (+ (* cx tile-size) 32) (* 2 (- anchor-x l)))
     :y (- (+ (* cy tile-size) 32) (* 2 (- anchor-y t)))
     :width (* 2 (- r l)) :height (* 2 (- b t))
     :image (mountain-addition-image id bounds)}))

(defn- blend-mountain-addition! [^Graphics2D g site scale opacity]
  (let [{:keys [image width height x y]} (mountain-addition-layer site)
        w (max 2 (int (* scale width)))
        h (max 2 (int (* scale height)))
        patch (BufferedImage. w h BufferedImage/TYPE_INT_ARGB_PRE)
        ^Graphics2D paint (.createGraphics patch)
        [cx cy] (second site)
        ax (+ (* cx tile-size) 32)
        ay (+ (* cy tile-size) 32)]
    (try
      (.setRenderingHint paint RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
      (.drawImage paint ^BufferedImage image 0 0 w h nil)
      (.setComposite paint AlphaComposite/DstIn)
      (.scale paint w h)
      (.setPaint paint (java.awt.RadialGradientPaint.
                        (float 0.5) (float 0.43) (float 0.59)
                        (float-array [0 0.57 1])
                        (into-array Color [(Color. 0 0 0 (int (* 255 opacity)))
                                           (Color. 0 0 0 (int (* 165 opacity)))
                                           (Color. 0 0 0 0)])))
      (.fillRect paint 0 0 1 1)
      (finally (.dispose paint)))
    (.drawImage g patch (int (+ ax (* scale (- x ax)))) (int (+ ay (* scale (- y ay)))) nil)))

(def ^:private regional-mountain-image
  (delay (let [image (load-resource-image "images/mountain_region_v7_1_1/southwest.png")]
           (let [target (scale-image image 3328 3328)
                 ^Graphics2D g (.createGraphics target)]
             (try
               (.translate g 64 -3136)
               (.setComposite g AlphaComposite/SrcAtop)
               (doseq [[id anchor :as site] mountain-system/polish-sites
                       :let [model (get @mountain-system/additions id)]
                       :when (every? layout/mountain-system-walls (mountain-system/translate anchor (:cells model)))]
                 (blend-mountain-addition! g site 1.0 0.96))
               (blend-mountain-addition! g ["mountain-terrace" [13 64]] 0.60 0.82)
               (doseq [{:keys [steps]} (:stairs layout/mountain-region)]
                 (blend-mountain-addition! g ["integrated-stone-stairway" (peek steps)] 0.53 0.73))
               (blend-mountain-addition! g ["waterfall-cliff" [32 68]] 0.55 0.81)
               (.setComposite g AlphaComposite/DstOut)
               (water-study/draw! g {:x 0 :y 3200 :width 3200 :height 3200} game-scenery)
               (doseq [[x y :as p] (into (into layout/road-cells mountain/platforms)
                                        (concat (:pass-cuts layout/mountain-region)
                                                (for [[x y] mountain-system/valley-clearings
                                                      dx [0 1] dy [0 1]]
                                                  [(+ x dx) (+ y dy)])))
                       :when (mountain-system/southwest? p)
                       :let [cx (+ (* x tile-size) 32) cy (+ (* y tile-size) 32)]]
                 (.setPaint g (java.awt.RadialGradientPaint.
                               (float cx) (float cy) (float 62)
                               (float-array [0 0.58 1])
                               (into-array Color [(Color. 0 0 0 255) (Color. 0 0 0 225) (Color. 0 0 0 0)])))
                 (.fillRect g (- cx 62) (- cy 62) 124 124))
               (finally (.dispose g)))
             target))))

(def ^:private regional-valley-image
  (delay
    (let [image (scale-image (load-resource-image "images/mountain_region_v7_1_1/valley-floor.png") 3328 3328)]
      (when config/terrain-polish?
        (let [^Graphics2D g (.createGraphics image)]
          (try
            (.setComposite g AlphaComposite/DstOut)
            (doseq [x (range 0 3328 8)
                    :let [start (+ 2770 (* 70 (Math/sin (/ x 160.0)))
                                         (* 25 (Math/sin (/ x 53.0))))]]
              (.setPaint g (java.awt.GradientPaint. (float x) (float start) (Color. 0 0 0 0)
                                                    (float x) (float (+ start 440))
                                                    (Color. 0 0 0 (if config/release-polish? 210 165))))
              (.fillRect g x (int start) 8 (- 3328 (int start))))
            (finally (.dispose g)))))
      image)))

(defn- draw-regional-valley! [^Graphics2D graphics camera]
  (when (and layout/mountain-region
             (intersects? camera {:x 0 :y 3200 :width 3200 :height 3200}))
    (let [^Graphics2D g (.create graphics)]
      (try
        (.clipRect g 0 3200 3200 3200)
        (.drawImage g ^BufferedImage @regional-valley-image -64 3136 nil)
        (doseq [[x y] mountain-system/valley-clearings
                :let [px (* x tile-size) py (* y tile-size)]
                :when (intersects? camera {:x px :y py :width 128 :height 128})]
          (.setPaint g (java.awt.RadialGradientPaint.
                        (float (+ px 59)) (float (+ py 66)) (float 72)
                        (float-array [0 0.53 1])
                        (into-array Color [(Color. 139 125 97 124) (Color. 132 122 96 83) (Color. 126 115 87 0)])))
          (.fillRect g (- px 13) (- py 6) 144 144)
          (.setColor g (Color. 145 137 115 133))
          (doseq [[u v] [[13 70] [27 91] [66 23] [89 38] [38 31] [105 81] [97 109] [54 104]]]
            (.fillRect g (+ px u) (+ py v) 4 3)))
        (doseq [[x y :as cell] (visible-cells camera 0)
                :when (and (mountain-system/southwest? cell)
                           (not (landscape/wet-cells cell)))
                :let [image (road-image cell)] :when image]
          (.drawImage g ^BufferedImage image (* x tile-size) (* y tile-size) nil))
        (finally (.dispose g))))))

(defn- regional-mountain-front [camera]
  (when layout/mountain-region
    (let [x (max 0 (long (Math/floor (:x camera))))
          y (max 3200 (long (Math/floor (:y camera))))
          right (min 3200 (long (Math/ceil (+ (:x camera) (:width camera)))))
          bottom (min 6400 (long (Math/ceil (+ (:y camera) (:height camera)))))]
      (when (and (< x right) (< y bottom))
        (let [w (- right x) h (- bottom y)]
          [{:kind :relief-rock :local-occlusion? true :natural? true
            :x x :y y :width w :height h :foot-y 6400
            :image (.getSubimage ^BufferedImage @regional-mountain-image (+ x 64) (- y 3136) w h)}])))))

(def ^:private canyon-image
  (memoize #(load-resource-image (str canyon/image-root % ".png"))))

(def ^:private canyon-front-image
  (memoize (fn [asset width height]
             (scale-image (canyon-image (name asset)) width height))))

(defn- canyon-front [camera]
  (when canyon/enabled?
    (let [[ox oy] (map #(* tile-size %) (:origin canyon/model))]
      (for [{:keys [x y foot-y asset width height] :as part} (:front @canyon/art)
            :let [placement (assoc part :x (+ ox x) :y (+ oy y) :foot-y (+ oy foot-y))]
            :when (and (not= :canyon-bridge (:kind part)) (intersects? camera placement))]
        (assoc placement :image (canyon-front-image asset width height))))))

(def ^:private canyon-region-bounds
  (zipmap [:x :y :width :height]
          (map #(* tile-size %) (concat canyon-system/origin canyon-system/size))))

(def ^:private canyon-region-image
  (delay
    (let [source (load-resource-image (if config/terrain-polish?
                                       "images/biome_v7_1_3/canyon.png"
                                       "images/canyon_region_v7_1_2/rock.png"))]
      (when config/release-polish?
        (let [^Graphics2D g (.createGraphics source)
              [west north] canyon-system/origin]
          (try
            (.setComposite g AlphaComposite/SrcAtop)
            (doseq [[[x y :as cell] depth] (sort (:depths layout/canyon-region))
                    :when (not ((:decks layout/canyon-region #{}) cell))
                    i (range 4)
                    :let [seed (hash [cell i])
                          px (+ (* (- x west) 32) 4 (mod seed 23))
                          py (+ (* (- y north) 32) (int (* depth 11.8)) 5 (mod (quot seed 29) 22))
                          width (+ 2 (mod seed 5))]]
              (.setColor g (Color. 47 32 25 70))
              (.fillPolygon g (int-array [px (+ px 2) (+ px width)])
                            (int-array [py (- py 2) (inc py)]) 3)
              (.setColor g (Color. 159 117 78 56))
              (.drawLine g (+ px 2) (- py 2) (+ px width -1) py))
            (finally (.dispose g)))))
      (scale-image source (:width canyon-region-bounds) (:height canyon-region-bounds)))))

(def ^:private canyon-talus
  (delay
    (let [^BufferedImage atlas @canyon-region-image
          rock (scale-image (sprites :sand-boulders) 54 54)
          w (.getWidth rock) h (.getHeight rock)
          [left top] canyon-system/origin]
      (vec (for [[x y :as cell] (sort (cond-> (:walls layout/canyon-region)
                                      config/terrain-polish?
                                      (into (filter #(= :terrain-blocked (layout/initial-objects %))
                                                    [[87 67] [88 67] [88 69]]))))
                 :let [u (+ (* (- x left) tile-size) 32)
                       v (+ (* (- y top) tile-size) 32)]
                 :when (<= (unsigned-bit-shift-right (.getRGB atlas u v) 24) 127)
                 :let [cx (+ (* x tile-size) 32) cy (+ (* y tile-size) 38)]]
             {:position cell :kind :sand-boulders :image rock :width w :height h
              :x (- cx (quot w 2)) :y (- cy (quot h 2)) :foot-y (+ cy (quot h 2))})))))

(defn- canyon-region-front [camera]
  (when layout/canyon-region
    (let [{left :x top :y} canyon-region-bounds
          x (max left (long (Math/floor (:x camera))))
          y (max top (long (Math/floor (:y camera))))
          right (min world-pixel-width (long (Math/ceil (+ (:x camera) (:width camera)))))
          bottom (min world-pixel-height (long (Math/ceil (+ (:y camera) (:height camera)))))]
      (when (and (< x right) (< y bottom))
        (let [w (- right x) h (- bottom y)]
          [{:kind :relief-rock :local-occlusion? true :natural? true
            :x x :y y :width w :height h :foot-y world-pixel-height
            :image (.getSubimage ^BufferedImage @canyon-region-image (- x left) (- y top) w h)}])))))

(defn- mountain-prop [position kind]
  (if (and mountain/redesigned? (mountain/props position))
    (case kind
      (:tent :raider-tent) nil
      :cairn :campfire
      kind)
    kind))

(defn scene-sprites
  "Scenery maps visual-only anchors to graphic kinds and is kept outside the world objects."
  ([objects camera] (scene-sprites objects camera {}))
  ([objects camera scenery]
   (let [positions (if v6/enabled?
                     (distinct (concat (visible-cells camera visual-culling-margin)
                                       (nearby-ridges camera)))
                     (visible-cells camera visual-culling-margin))
         occupied (into #{} (mapcat (fn [p] (when-let [o (objects p)] (buildings/cells p o)))) positions)]
     (->> (concat (relief/foregrounds scenery camera)
                  (water-study/foregrounds scenery camera)
                  (remove #(relief/replaces-rock? scenery %)
                          (concat (mountain-front camera)
                                  (when-not (:canyon-system? scenery) (canyon-front camera))))
                  (mountain-system-front camera)
                  (when (:regional-mountain? scenery) (regional-mountain-front camera))
                  (when (and (:canyon-system? scenery) layout/canyon-region
                             (intersects? camera canyon-region-bounds))
                    (concat (filter #(intersects? camera %) @canyon-talus) (canyon-region-front camera)))
                  (when-let [arch (and (:regional-mountain? scenery) (:arch layout/mountain-region))]
                    [(mountain-addition-layer arch)])
                  (for [position positions
                :let [object (get objects position)
                      planned (when (:world-art scenery) (layout/settlement-placements position))
                      placement (cond
                                  (and planned (or (not (or (:decorative? planned) (:gate? planned)))
                                                   (not (occupied position))))
                                  (settlement-placement planned)
                                  (buildings/building? object)
                                  (building-placement position (if (= :fence (:kind object))
                                                                (assoc object :connections (fence-connections objects position)) object))
                                  object (when-let [kind (sprite-kind position object)]
                                           (when (sprites kind) (place-sprite position kind (= :tree object))))
                                  (and (not (occupied position)) (not (layout/settlement-clearing position)))
                                  (or (when-let [kind (get scenery position)]
                                        (scenery-placement position kind occupied))
                                      (when (and config/wetlands? (:world-art scenery))
                                        (wetlands/placement position))
                                      (when (and config/meadows? (:world-art scenery))
                                        (meadows/placement position))
                                      (when-let [kind (mountain-prop position (get decorations position))]
                                        (when-not (and v5/enabled? (v5/ground-props kind))
                                          (sprite-placement position kind)))
                                      (when (:biome-polish? scenery)
                                        (biome-polish/placement position))
                                      (forest/extra-prop scenery position)))]
                :when placement] placement))
          (map #(relief/finish-prop scenery %))
          (map #(world-props/decorate scenery objects %))
          (map #(forest/decorate scenery %))
          (map #(world-terrain/decorate scenery %))
          (filter #(intersects? camera %))
          (sort-by (juxt :foot-y :x :kind))))))

(def ^:private bridge-source
  (delay
    (let [source (load-resource-image (visual-path :buildings "bridge"))
          ;; Cancel the deck's vertical rise while keeping the posts upright.
          shift #(Math/round (* 0.43 %))
          [left top right bottom]
          (reduce (fn [[left top right bottom] [x y]]
                    [(min left x) (min top y) (max right x) (max bottom y)])
                  [Integer/MAX_VALUE Integer/MAX_VALUE 0 0]
                  (for [x (range (.getWidth source)) y (range (.getHeight source))
                        :when (pos? (unsigned-bit-shift-right (.getRGB source x y) 24))]
                    [x (+ y (shift x))]))
          margin 4
          flatten (BufferedImage. (+ 1 (- right left) (* 2 margin))
                                  (+ 1 (- bottom top) (* 2 margin))
                                  BufferedImage/TYPE_INT_ARGB)
          graphics (.createGraphics flatten)]
      (try
        (doseq [x (range left (inc right))
                :let [u (+ margin (- x left)) y (+ margin (- (shift x) top))
                      h (.getHeight source)]]
          (.drawImage graphics source u y (inc u) (+ y h) x 0 (inc x) h nil))
        (finally (.dispose graphics)))
      flatten)))

(def ^:private falls
  (delay
    (let [sill (load-resource-image (v41-path "fall_sill"))
          rockbeds (when v5/enabled? (mapv #(load-resource-image (v5/path :cascade %)) (range 4)))
          flows (if config/final-polish?
                  (mapv #(load-resource-image (str "images/world_v7_2_final/fall-" % ".png")) (range 8))
                  (mapv #(load-resource-image (v41-path (str "fall_flow_" %))) (range 6)))]
      (mapv (fn [row]
              (let [center (long (Math/floor (landscape/river-center (+ row 0.5))))
                    west (first (remove #(landscape/water-blocks [% row]) (iterate dec center)))
                    east (first (remove #(landscape/water-blocks [% row]) (iterate inc center)))
                    width (* (+ 2 (- east west)) tile-size)
                    height 156]
                {:x (- (* west tile-size) tile-size) :y (- (* row tile-size) 76)
                 :width width :height height :image sill :flows flows
                 :rockbed (when rockbeds (nth rockbeds (mod row (count rockbeds))))}))
            landscape/waterfall-rows))))

(defn- flat-bridge [west east y stone?]
  (let [width (- (* (inc (- east west)) tile-size) 38)
        image (BufferedImage. width 43 BufferedImage/TYPE_INT_ARGB)
        ^Graphics2D g (.createGraphics image)]
    (try
      (.setColor g (Color. 34 39 29 100))
      (.fillRect g 3 10 (- width 6) 30)
      (doseq [x (range 4 (- width 4) 8)
              :let [w (min 7 (- width x 4)) offset (mod (hash x) 5)]]
        (.setColor g (if stone? (Color. 75 74 70) (Color. 86 65 43)))
        (.fillRect g x (+ 6 offset) w 28)
        (.setColor g (if stone? (Color. (+ 132 offset) (+ 127 offset) 114) (Color. (+ 133 offset) (+ 100 offset) 64)))
        (.fillRect g x (+ 5 offset) (- w 1) 24)
        (.setColor g (if stone? (Color. 158 151 133) (Color. 166 126 78)))
        (.fillRect g x (+ 5 offset) 2 24)
        (.setColor g (Color. 62 53 36))
        (.fillRect g (+ x 3) (+ 8 offset) 2 2)
        (.fillRect g (+ x 3) (+ 25 offset) 2 2))
      (finally (.dispose g)))
    {:image image :x (+ (* west tile-size) 19) :y (+ (* y tile-size) 7)
     :width width :height (.getHeight image)}))

(def ^:private canyon-deck-images
  (delay
    (mapv (fn [{[x y] :at :keys [kind radius] :or {radius 1}}]
            (let [{:keys [^BufferedImage image width] :as deck}
                  (flat-bridge (- x radius) (+ x radius) y (#{:stone :natural} kind))
                  g (.createGraphics image)
                  stone? (#{:stone :natural} kind)]
              (try
                (.setColor g (if stone? (Color. 105 73 45) (Color. 65 41 25)))
                (doseq [side [5 32]]
                  (if (= :suspended kind)
                    (let [x-points (mapv #(quot (* % (dec width)) 16) (range 17))
                          y-points (mapv #(+ side (int (* 7 (Math/sin (* Math/PI (/ % 16.0)))))) (range 17))]
                      (.drawPolyline g (int-array x-points) (int-array y-points) 17))
                    (.fillRect g 0 side width (if (= :natural kind) 6 3))))
                (doseq [post (range 5 width (case kind :reinforced 22 :suspended 42 38))]
                  (.fillRect g post 1 (if stone? 7 4) 38))
                (doseq [anchor [2 (- width 18)]]
                  (.setColor g (if stone? (Color. 110 78 54) (Color. 72 45 27)))
                  (.fillRect g anchor 1 16 39)
                  (.setColor g (if stone? (Color. 177 126 81) (Color. 155 105 59)))
                  (.fillRect g (+ anchor 2) 1 11 4)
                  (.fillRect g (+ anchor 2) 34 11 4))
                (when config/terrain-polish?
                  (.setColor g (Color. 42 30 23 155))
                  (.fillRect g 8 31 (- width 16) 7)
                  (.setColor g (if stone? (Color. 196 154 105) (Color. 171 121 73)))
                  (doseq [anchor [6 (- width 12)]]
                    (.fillRect g anchor 0 5 42)
                    (.drawLine g anchor 36 (+ anchor 8) 26))
                  (when (= kind :suspended)
                    (doseq [x (range 18 (- width 16) 12)
                            :let [sag (int (* 10 (Math/sin (* Math/PI (/ x (double width))))))]]
                      (.drawLine g x (+ 2 sag) x 27))
                    (doseq [x (range 4 (dec width))]
                      (.fillRect g x (+ 2 (int (* 10 (Math/sin (* Math/PI (/ x (double width))))))) 2 2))))
                (when config/release-polish?
                  (doseq [x [1 (- width 20)]]
                    (.setColor g (Color. 44 37 31 116))
                    (.fillOval g x 30 19 12)
                    (.setColor g (Color. 143 106 72))
                    (.fillPolygon g (int-array [x (+ x 11) (+ x 17) (+ x 4)])
                                  (int-array [25 23 29 35]) 4)))
                (finally (.dispose g)))
              (assoc deck :y (+ (* y tile-size) 13))))
          canyon-system/bridges)))

(def ^:private water-scenery
  (delay
    (let [bridges (for [[[_ y] {:keys [west east marsh?]}] landscape/bridges
                        :let [width (- (* (inc (- east west)) tile-size) 20)
                              image (scale-image @bridge-source width Integer/MAX_VALUE)]]
                    (if (or marsh? (and v6/enabled? (#{36 58 83} y)))
                      (flat-bridge west east y (not marsh?))
                      {:image image :x (+ (* west tile-size) 10)
                       :y (- (+ (* y tile-size) 27) (quot (.getHeight image) 2))
                       :width (.getWidth image) :height (.getHeight image)}))
          decks (when-not v5/enabled? (for [[ox oy] [[63 51] [65 54] [68 55] [71 59]]
                      :let [[[bx by] [x y] :as landing]
                            (first (sort-by (fn [[[x y] _]]
                                              [(+ (abs (- x ox)) (abs (- y oy))) x y])
                                            (for [dx (range -2 3) dy (range -2 3)
                                                  :let [bank [(+ ox dx) (+ oy dy)]]
                                                  :when (not (or (landscape/wet-cells bank)
                                                                 (layout/initial-objects bank)))
                                                  p (layout/neighbors bank)
                                                  :when (landscape/water-blocks p)]
                                              [bank p])))]
                      :when landing
                      :let [deck (first (prop-variants :boardwalk))
                            cx (* (+ bx 0.5 (* 0.27 (- x bx))) tile-size)
                            cy (* (+ by 0.5 (* 0.27 (- y by))) tile-size)
                            width (if (= x bx) 80 112)
                            height (if (= x bx) 126 108)]]
                  {:image deck :x (long (- cx (quot width 2))) :y (long (- cy (quot height 2)))
                   :width width :height height}))
          islets (for [[x y :as p] [[46 72] [92 54] [8 48] [70 47]]
                       :when (and (landscape/water-blocks p)
                                  (every? landscape/water-blocks (layout/neighbors p)))
                       :let [variants (prop-variants :islet)
                             image (nth variants (mod (hash p) (count variants)))]]
                   {:image image :x (- (* x tile-size) 32) :y (- (* y tile-size) 36)
                    :width (.getWidth image) :height (.getHeight image)})]
      (concat islets decks bridges @falls))))

(defn- draw-water-scenery! [graphics camera]
  (doseq [{:keys [image x y width height rockbed] :as scenery} @water-scenery :when (intersects? camera scenery)]
    (.drawImage graphics ^BufferedImage image (int x) (int y) (int width) (int height) nil)
    (when rockbed
      (.drawImage graphics ^BufferedImage rockbed (int x) (int y) (int width) (int height) nil))))

(defn water-visible? [camera]
  (and camera (or (some #(intersects? camera %) @falls)
                  (some landscape/water-blocks (visible-cells camera 0)))))

(def ^:private marsh-haze
  (delay (when v5/enabled?
           (mapv (fn [i [x y]]
                   {:x (* x tile-size) :y (* y tile-size) :width 232 :height 110
                    :image (load-resource-image (v5/path :marsh-haze i))})
                 (range) [[63 51] [66 55] [68 57] [70 59]]))))

(defn- ripples-in [camera]
  (into []
        (keep (fn [[x y :as p]]
                (when (and (landscape/water-blocks p)
                           (or (not (lake/local-cell? p))
                               (every? landscape/water-blocks (layout/neighbors p)))
                           (not= :ice-water (regional-water p))
                           (< (reduce + (landscape/shore-masks p)) 2)
                           (zero? (mod (+ (* 23 x) y) 3)))
                  {:x (* x tile-size) :y (* y tile-size) :width tile-size :height tile-size
                   :offset-x (* 7 y) :offset-y (* 11 x)
                   :river? (< (abs (- x (landscape/river-center y))) 3)})))
        (visible-cells camera 0)))

(def ^:private legacy-ripple-color (Color. 162 213 217 70))

(defn- draw-water-motion! [^Graphics2D graphics camera phase ripples scenery]
  (.setColor graphics legacy-ripple-color)
  (doseq [{:keys [x y offset-x offset-y river?] :as ripple} ripples
          :when (and (intersects? camera ripple) (not (water-study/replaces-motion? scenery ripple)))]
    (let [px (+ x 8 (mod (+ offset-x (if river? (quot phase 5) phase)) 38))
          py (+ y 14 (mod (+ offset-y (* phase (if river? 3 1))) 36))]
      (.fillRect graphics px py 12 2)
      (.fillRect graphics (+ px 5) (+ py 5) 7 1)))
  (doseq [{:keys [flows x y width height] :as fall} @falls
          :when (and (intersects? camera fall) (not (water-study/replaces-motion? scenery fall)))]
    (.drawImage graphics ^BufferedImage (nth flows (mod phase (count flows)))
                (int x) (int y) (int width) (int height) nil))
  (doseq [{:keys [image x y width height] :as haze} @marsh-haze :when (intersects? camera haze)]
    (.drawImage graphics ^BufferedImage image (+ (int x) (int (* 8 (Math/sin (/ phase 15.0)))))
                    (int y) nil))
  (water-study/draw-motion! graphics camera scenery phase)
  (when (and config/wetlands? (:world-art scenery))
    (wetlands/draw-ripples! graphics camera phase)))

(def ^:private character-prefixes {:blue "player" :red "bot" :bandits "bandit"})
(def ^:private directions [:up :down :left :right])

(def ^:private character-sprites
  (into {}
        (for [[team prefix] character-prefixes, direction directions, frame (range 3)
              :let [path (str "images/characters/" prefix "_" (name direction) "_" frame ".png")
                    image (load-resource-image path)]]
          [[team direction frame] (if (= tile-size (.getWidth image) (.getHeight image))
                                    image
                                    (scale-image image tile-size tile-size))])))

(defn character-sprite [team direction frame]
  (get character-sprites [team direction frame]))

(defn- bridge-lift [position]
  (if (landscape/bridge-cells position) (quot tile-size 4) (layout/surface-lift position)))

(defn- position-sample [[x y :as position]]
  [x y (bridge-lift position)])

(defn- interpolate [from to progress]
  (if (zero? progress)
    from
    (mapv (fn [a b] (+ a (* progress (- b a)))) from to)))

(defn- active-steps [steps now]
  (vec (drop-while #(<= (:end %) now) steps)))

(defn- step-position [{:keys [from to start end]} now]
  (interpolate from to (max 0.0 (/ (- now start) (double (- end start))))))

(defn- limit-motion-delay [steps now]
  (let [duration (- (:end (peek steps)) now)
        limit (* 2 config/move-animation-ms)]
    (if (<= duration limit)
      steps
      ;; Keep the current point and each confirmed corner, while compressing
      ;; the remaining timeline after a burst of packets.
      (let [shift (fn [time] (+ now (* (/ (- time now) duration) limit)))]
        (mapv (fn [index {:keys [start end] :as step}]
                (if (zero? index)
                  (assoc step :from (step-position step now) :start now :end (shift end))
                  (assoc step :start (shift start) :end (shift end))))
              (range) steps)))))

(defn update-character-motion [previous players now]
  (into {}
        (for [[id {:keys [x y hp] facing :direction}] players
              :let [old (get previous id)
                    target [x y]
                    [old-x old-y] (:target old target)
                    dx (- x old-x) dy (- y old-y)
                    direction (get {[1 0] :right [-1 0] :left [0 1] :down [0 -1] :up}
                                   [dx dy])
                    waiting (active-steps (:steps old) now)
                    hit-until (if (and old hp (< hp (:hp old (:hp config/player-combat))))
                                (+ now 420) (:hit-until old 0))
                    motion (cond
                direction
                (let [start (or (:end (peek waiting)) now)
                      step {:from (position-sample [old-x old-y]) :to (position-sample target)
                            :direction direction :start start :end (+ start config/move-animation-ms)}]
                  {:target target :direction direction :began (if (seq waiting) (:began old) now)
                   :steps (limit-motion-delay (conj waiting step) now)})
                (= target (:target old)) (assoc old :steps waiting)
                :else {:target target :direction (or facing (:direction old) :down) :steps []})]]
          [id (cond-> (assoc motion :hit-until hit-until)
                hp (assoc :hp hp))])))

(defn visual-players [players motion now]
  (into {}
        (for [[id player] players
              :let [step (first (active-steps (get-in motion [id :steps]) now))
                    hit? (< now (get-in motion [id :hit-until] 0))]]
          [id (cond-> (if step
                (let [[x y lift] (step-position step now)]
                  (assoc player :x x :y y :bridge-lift lift))
                player)
                hit? (assoc :hit? true))])))

(defn moving? [motion now]
  (some #(or (< now (:hit-until % 0)) (seq (active-steps (:steps %) now))) (vals motion)))

(defn character-poses [motion now]
  (into {}
        (for [[id {:keys [direction began steps]}] motion
              :let [step (first (active-steps steps now))
                    frame-ms (/ config/move-animation-ms 3.0)
                    frame (if step (mod (inc (long (/ (- now began) frame-ms))) 3) 0)]]
          [id {:direction (:direction step direction) :frame frame}])))

(defn player-markers [players]
  (mapcat
   (fn [[[x y] occupants]]
     (let [occupants (sort-by (comp str key) occupants)
           count-players (count occupants)]
       (map-indexed
        (fn [index [id player]]
          (let [lift (:bridge-lift player (bridge-lift [x y]))
                cell [(Math/round (double x)) (Math/round (double y))]
                elevated? (or ((:landings layout/mountain-region #{}) cell)
                              (pos? (get-in layout/canyon-region [:lifts cell] 0)))]
          {:id id :on-stairs? (boolean elevated?)
           :x (+ (* x tile-size) (quot tile-size 2)
                 (int (* 34 (- index (/ (dec count-players) 2.0)))))
           :y (- (+ (* y tile-size) 37) (if layout/mountain-region lift 0))
           :foot-y (- (* (inc y) tile-size) lift)
           :team (:team player)
           :hp (:hp player) :max-hp (:max-hp player) :hit? (:hit? player)
           :label (or (:name player) (str id))}))
        occupants)))
   (sort-by key (group-by (fn [[_ player]] [(:x player) (:y player)]) players))))

(defn- draw-legacy-marker! [graphics x y]
  (.setColor graphics (Color. 27 37 30))
  (.fillOval graphics (- x 18) (- y 18) 36 36)
  (.setColor graphics Color/WHITE)
  (.fillOval graphics (- x 16) (- y 16) 32 32)
  (.setColor graphics (Color. 110 116 109))
  (.fillOval graphics (- x 14) (- y 14) 28 28))

(defn- draw-player! [graphics camera poses {:keys [id x y foot-y team label hp max-hp hit?]}]
  (let [{:keys [direction frame]} (get poses id {:direction :down :frame 0})
        sprite ^BufferedImage (character-sprite team direction frame)
        width (if sprite (.getWidth sprite) 36)
        height (if sprite (.getHeight sprite) 36)
        left (- x (quot width 2))
        top (if sprite (- foot-y height) (- y 18))]
    (when (intersects? camera {:x left :y top :width width :height height})
      (if sprite
        (.drawImage graphics sprite (Math/round (double left)) (Math/round (double top)) nil)
        (draw-legacy-marker! graphics (Math/round (double x)) (Math/round (double y))))
      (let [metrics (.getFontMetrics graphics)
            label-width (.stringWidth metrics label)
            label-x (max (:x camera)
                         (min (- x (quot label-width 2))
                              (- (+ (:x camera) (:width camera)) label-width)))
            above (+ top (if (= :bandits team) -7 3))
            label-y (if (< (- above (.getAscent metrics)) (:y camera))
                      (+ top height (.getAscent metrics))
                      above)]
        (when (:names @theme/settings)
          (.setColor graphics (Color. 27 37 30))
          (.drawString graphics label (int (inc label-x)) (int (inc label-y)))
          (.setColor graphics Color/WHITE)
          (.drawString graphics label (int label-x) (int label-y)))
        (when (= :bandits team)
          (let [bar-width 34 bar-x (- (int x) 17)
                bar-y (+ (int label-y) 3)]
            (.setColor graphics (Color. 23 20 29))
            (.fillRect graphics bar-x bar-y bar-width 5)
            (.setColor graphics (if hit? (Color. 249 121 108) (Color. 174 105 208)))
            (.fillRect graphics (inc bar-x) (inc bar-y) (int (* 32 (/ hp max-hp))) 3)))
        (when hit?
          (.setColor graphics (Color. 255 102 105))
          (.fillRect graphics (+ (int x) 13) (+ (int top) 13) 10 2)
          (.fillRect graphics (+ (int x) 17) (+ (int top) 9) 2 10))))))

(defn- viewport-transform! [^Graphics2D graphics camera]
  (.setRenderingHint graphics RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
  (let [[x y] (raster-origin camera)]
    (.translate graphics (int (- x)) (int (- y))))
  (.clipRect graphics 0 0 world-pixel-width world-pixel-height))

(defn raster-size [{:keys [width height raster-scale] :or {raster-scale 1}}]
  [(int (Math/ceil (* width raster-scale)))
   (int (Math/ceil (* height raster-scale)))])

(defn- raster-transform! [^Graphics2D graphics camera]
  (let [scale (double (:raster-scale camera 1))]
    (.scale graphics scale scale))
  (viewport-transform! graphics camera))

(defn- draw-ground-image! [^Graphics2D graphics {:keys [^BufferedImage ground bounds]}]
  (let [{:keys [x y raster-scale] :or {raster-scale 1}} bounds]
    (if (= 1 raster-scale)
      (.drawImage graphics ground (int x) (int y) nil)
      (let [transform (java.awt.geom.AffineTransform/getTranslateInstance x y)
            inverse (/ 1.0 raster-scale)]
        (.scale transform inverse inverse)
        (.drawImage graphics ground transform nil)))))

(defn- draw-entrances! [^Graphics2D graphics objects camera]
  (doseq [[x y :as anchor] (visible-cells camera 2)
          :let [entry (objects anchor)
                [w h] (if (buildings/building? entry)
                        (get-in buildings/catalog [(:kind entry) :size])
                        (when (= entry :house) [2 1]))]
          :when (and w (> w 1))
          :let [[ex ey :as p] [(+ x (dec w)) (+ y h)]
                sides [[ex (dec ey)] [(inc ex) ey] [ex (inc ey)] [(dec ex) ey]]
                joins (reduce + (keep-indexed (fn [i side] (when (layout/road-cells side) (bit-shift-left 1 i)))
                                              sides))]
          :when (and (config/in-bounds? p) (not (objects p))
                     (not (landscape/wet-cells p)) (not (layout/road-cells p)) (pos? joins))]
    (.drawImage graphics ^BufferedImage (get-in road-assets [:stone (bit-or 1 joins)])
                (* (first p) tile-size) (* (second p) tile-size) nil)))

(def ^:private saddle-assets
  (mapv #(load-resource-image (v41-path (str "saddle_" %))) (range 4)))

(defn- draw-ridge-saddles! [^Graphics2D graphics objects camera]
  (let [anchors (filter (fn [[p [kind]]] (and (ridge-kinds kind) (= kind (objects p))))
                        landscape/landmarks)]
    (doseq [[[ax ay :as a] [_ aw ah]] anchors
            [[bx by :as b] [_ bw bh]] anchors
            :when (and (neg? (compare a b)) (<= (+ (abs (- ax bx)) (abs (- ay by))) 5))
            :let [center-x (* tile-size (/ (+ ax bx (/ (+ aw bw) 2.0)) 2.0))
                  center-y (* tile-size (/ (+ ay by ah bh) 2.0))
                  x (- (int center-x) 125) y (- (int center-y) 134)
                  area {:x x :y y :width 256 :height 144}]
            :when (intersects? camera area)]
      (.drawImage graphics ^BufferedImage (nth saddle-assets (mod (hash [a b]) 4)) x y nil))))

(defn- draw-ground-props! [^Graphics2D graphics objects camera]
  (doseq [p (visible-cells camera 4)
          :let [kind (decorations p)]
          :when (and (v5/ground-props kind) (not (objects p)))
          :let [{:keys [x y image] :as placement} (sprite-placement p kind)]
          :when (intersects? camera placement)]
    ;; Preserve the viewport strip clip while keeping decals clear of the road and bank.
    (doseq [[cx cy :as cell] (visual-cells-touched placement)
            :when (and (config/in-bounds? cell) (not (layout/road-cells cell))
                       (not (landscape/wet-cells cell)))]
      (let [g ^Graphics2D (.create graphics)]
        (try
          (.clipRect g (* cx tile-size) (* cy tile-size) tile-size tile-size)
          (.drawImage g ^BufferedImage image (int x) (int y) nil)
          (finally (.dispose g)))))))

(def ^:private regional-decals
  (delay
    (when v6/enabled?
      (mapv (fn [[cell file]]
              (let [[x y] (map #(* tile-size %) cell)
                    ^BufferedImage image (composition-image file)]
                {:x x :y y :width (.getWidth image) :height (.getHeight image) :image image}))
            (cond-> [[[31 4] "forest-mat"] [[5 6] "forest-mat"] [[9 32] "forest-mat"]
                     [[18 81] "snow-drifts"] [[26 85] "snow-drifts"]]
              (not canyon/enabled?) (into [[[81 84] "dune-basin"] [[85 66] "dune-north"]
                                           [[80 88] "desert-court"]]))))))

(defn- draw-regional-decals! [^Graphics2D graphics camera]
  (doseq [{:keys [x y image] :as decal} @regional-decals
          :when (intersects? camera decal)
          [cx cy :as p] (visual-cells-touched decal)
          :when (and (config/in-bounds? p) (not (layout/road-cells p))
                     (not (landscape/wet-cells p)))
          :let [g ^Graphics2D (.create graphics)]]
    (try
      (.clipRect g (* cx tile-size) (* cy tile-size) tile-size tile-size)
      (.drawImage g ^BufferedImage image (int x) (int y) nil)
      (finally (.dispose g)))))

(def ^:private mountain-chunk
  (memoize
   (fn [layer x y]
     (let [^BufferedImage source (load-resource-image (str mountain/image-root (when layer (str (name layer) "_")) x "_" y ".png"))
           scale (:scale mountain/art 1)
           ^BufferedImage image (if (= scale 1)
                                  source
                                  (let [image (BufferedImage. (quot (.getWidth source) scale)
                                                              (quot (.getHeight source) scale)
                                                              BufferedImage/TYPE_INT_ARGB)
                                        graphics (.createGraphics image)]
                                    (try
                                      (.setRenderingHint graphics RenderingHints/KEY_INTERPOLATION
                                                         RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
                                      (.drawImage graphics source 0 0 (.getWidth image) (.getHeight image) nil)
                                      (finally (.dispose graphics)))
                                    image))
           [ox oy] (map #(* tile-size %) (:origin mountain/model))
           left (+ ox x) top (+ oy y)
           view {:x left :y top :width (.getWidth image) :height (.getHeight image)}
           wet (filter landscape/wet-cells (visible-cells view 0))]
       (when (seq wet)
         (let [graphics (.createGraphics image)]
           (try
             (.setComposite graphics AlphaComposite/Clear)
             (doseq [[cx cy :as p] wet :when (not (lake/local-cell? p))]
               (.fillRect graphics (- (* cx tile-size) left)
                          (- (* cy tile-size) top) tile-size tile-size))
             (.setComposite graphics AlphaComposite/DstOut)
             (doseq [[cx cy :as p] wet
                     :let [^BufferedImage cut (:cut (lake/fragment p))]
                     :when cut]
               (.drawImage graphics cut (- (* cx tile-size) left)
                           (- (* cy tile-size) top) nil))
             (finally (.dispose graphics)))))
       image))))

(defn- draw-mountain! [^Graphics2D graphics camera]
  (when (and mountain/enabled? (not layout/mountain-region))
    (let [[ox oy] (map #(* tile-size %) (:origin mountain/model))]
      (doseq [[layer chunks] (if mountain/redesigned?
                               [[:base (:base mountain/art)] [:tread (:tread mountain/art)]]
                               [[nil (:chunks mountain/model)]])
              [u v width height] chunks
              :let [x (+ ox u) y (+ oy v)]
              :when (intersects? camera {:x x :y y :width width :height height})]
        (.drawImage graphics ^BufferedImage (mountain-chunk layer u v) (int x) (int y) nil)))))

(def ^:private canyon-chunk
  (memoize
   (fn [layer u v w h]
     (let [image (BufferedImage. w h BufferedImage/TYPE_INT_ARGB)
           g (.createGraphics image)
           [ox oy] (map #(* tile-size %) (:origin canyon/model))
           left (+ ox u) top (+ oy v)]
       (try
         (.setRenderingHint g RenderingHints/KEY_INTERPOLATION
                            RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
         (.drawImage g ^BufferedImage (canyon-image (str (name layer) "_" u "_" v)) 0 0 w h nil)
         (.setComposite g AlphaComposite/Clear)
         (doseq [[x y :as p] (visible-cells {:x left :y top :width w :height h} 0)
                 :when (landscape/wet-cells p)]
           (.fillRect g (- (* x tile-size) left) (- (* y tile-size) top) tile-size tile-size))
         (finally (.dispose g)))
       image))))

(defn- draw-canyon-bridges! [^Graphics2D graphics camera]
  (let [[ox oy] (map #(* tile-size %) (:origin canyon/model))]
    (doseq [{:keys [x y width height kind asset]} (:front @canyon/art)
            :let [placement {:x (+ ox x) :y (+ oy y) :width width :height height}]
            :when (and (= :canyon-bridge kind) (intersects? camera placement)
                       (not (and config/terrain-polish? layout/canyon-region
                                 (< (:y placement) (* 72 tile-size)))))]
      (.drawImage graphics ^BufferedImage (canyon-image (name asset))
                  (int (:x placement)) (int (:y placement)) (int width) (int height) nil)))
  (when config/terrain-polish?
    (doseq [x [86 87 88] :let [y 68 px (* x tile-size) py (* y tile-size)]
            :when (and layout/canyon-region
                       (intersects? camera {:x px :y py :width tile-size :height tile-size}))
            :let [^BufferedImage road (road-image [x y])] :when road]
      (.drawImage graphics road (int px) (int py) nil))))

(defn- draw-canyon! [^Graphics2D graphics camera]
  (when canyon/enabled?
    (let [[ox oy] (map #(* tile-size %) (:origin canyon/model))]
      (doseq [layer [:base :floor]
              [u v w h] (layer @canyon/art)
              :let [x (+ ox u) y (+ oy v)]
              :when (intersects? camera {:x x :y y :width w :height h})]
        (.drawImage graphics ^BufferedImage (canyon-chunk layer u v w h) (int x) (int y) nil))
      (draw-canyon-bridges! graphics camera))))

(def ^:private lake-ground-tile
  (memoize
   (fn [[x _ :as p]]
     (let [^BufferedImage land (detailed-ground p)
           ^BufferedImage original (cached-terrain p)
           image (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_RGB)]
       (doseq [u (range tile-size)
               :let [weight (int (Math/round (* 8.0 (lake/blend-strength (+ (* x tile-size) u)))))]
               v (range tile-size)]
         (.setRGB image u v (mix-ground-rgb (.getRGB original u v) (.getRGB land u v) weight)))
       image))))

(defn draw-ground-layers! [graphics objects camera]
  (let [[left top right bottom] lake/bounds
        lake-view {:x (* left tile-size) :y (* top tile-size)
                   :width (* (- right left) tile-size) :height (* (- bottom top) tile-size)}
        shore-cells (when (and lake/enabled? (intersects? camera lake-view))
                      (filterv lake/affected-cell? (visible-cells camera 0)))]
    (draw-terrain! graphics camera)
    (doseq [[x y :as p] shore-cells :when (lake/repaint-ground? p)
            :let [px (* x tile-size) py (* y tile-size)]]
      (.drawImage graphics ^BufferedImage (lake-ground-tile p) px py nil)
      (when-let [road (when (or layout/mountain-region (not (mountain/route-cells p))) (road-image p))]
        (.drawImage graphics ^BufferedImage road px py nil)))
    (draw-mountain! graphics camera)
    (draw-canyon! graphics camera)
    (if v6/enabled? (draw-regional-decals! graphics camera)
        (draw-ridge-saddles! graphics objects camera))
    (if v5/enabled? (draw-ground-props! graphics objects camera) (draw-entrances! graphics objects camera))
    (draw-grass! graphics objects camera)
    (doseq [[x y :as p] shore-cells
            :let [^BufferedImage shore (:image (lake/fragment p))]]
      (.drawImage graphics shore (* x tile-size) (* y tile-size) nil))
    (draw-water-scenery! graphics camera)))

(def ^:private baked-ground?
  (delay (and v6/enabled? (some? (io/resource (terrain-chunk-path :ground 0 0))))))

(defn- draw-ground! [graphics objects camera]
  (if layout/mountain-region
    (let [span (* terrain-chunk-cells tile-size)]
      (doseq [cy (range (quot (:y camera) span) (inc (quot (+ (:y camera) (:height camera) -1) span)))
              cx (range (quot (:x camera) span) (inc (quot (+ (:x camera) (:width camera) -1) span)))
              :let [x (* cx span) y (* cy span)
                    ^Graphics2D g (.create graphics)]]
        (try
          (.clipRect g x y span span)
          (if-let [image (when (or (>= cx 5) (< cy 5)) (terrain-chunk :ground cx cy))]
            (.drawImage g ^BufferedImage image x y nil)
            (draw-ground-layers! g objects {:x x :y y :width span :height span}))
          (finally (.dispose g)))))
    (if (and @baked-ground? (= layout/initial-objects objects))
      (draw-chunks! graphics camera :ground #(draw-ground-layers! %1 objects %2))
      (draw-ground-layers! graphics objects camera))))

(def ^:private study-bank
  (memoize
   (fn [[x y :as p] bounds]
     (let [mask (landscape/shore-masks p)
           ^BufferedImage land (detailed-ground p)
           pressed? (and (landscape/wet-cells p) (= [1 1 1 1] mask))
           patch (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_ARGB_PRE)]
       (doseq [v (range 0 tile-size 2) u (range 0 tile-size 2)
               :let [tx (/ (+ u 1.0) tile-size) ty (/ (+ v 1.0) tile-size)
                     wobble (* 0.055 (Math/sin (+ (* 0.23 (+ u (* x tile-size)))
                                                 (* 0.17 (+ v (* y tile-size))))))
                     dry (- (+ (blend-mask mask tx ty) wobble)
                            (if pressed? (* 0.74 (Math/pow (* 16 tx (- 1 tx) ty (- 1 ty)) 2)) 0))
                     edge (if bounds
                            (let [px (+ (* x tile-size) u) py (+ (* y tile-size) v)
                                  bx (:x bounds) by (:y bounds)
                                  distance (min (- px bx) (- py by) (- (+ bx (:width bounds) -2) px)
                                                (- (+ by (:height bounds) -2) py))
                                  t (max 0.0 (min 1.0 (/ distance 84.0)))]
                              (* t t (- 3.0 (* 2.0 t))))
                            1.0)
                     alpha (int (* edge (max 0 (min 255 (* 1800 (- 0.74 dry))))))
                     rgb (bit-and 0xffffff (.getRGB land u v))]
               :when (pos? alpha)
               dv [0 1] du [0 1]]
         (.setRGB patch (+ u du) (+ v dv) (unchecked-int (bit-or (bit-shift-left alpha 24) rgb))))
       patch))))

(def ^:private canyon-sand
  (memoize
    (fn [[x y :as cell]]
      (let [^BufferedImage sand (detailed-ground cell)
            bridges (filter (fn [[bx by]] (and (<= (abs (- x bx)) 3) (<= (abs (- y by)) 3)
                                               (or (not config/terrain-polish?) (>= by 72))))
                            canyon/bridges)
            oases (filter (fn [[ox oy]] (and (<= (abs (- x ox)) 8) (<= (abs (- y oy)) 7)))
                          landscape/oasis-sites)
            edge? (or (< x 56) (< y 59))]
        (if (and (empty? bridges) (empty? oases) (not edge?))
          sand
          (let [image (BufferedImage. tile-size tile-size BufferedImage/TYPE_INT_ARGB)]
            (doseq [v (range tile-size) u (range tile-size)
                    :let [px (+ x (/ u 64.0)) py (+ y (/ v 64.0))
                          bridge (reduce min 1.0
                                         (map (fn [[bx by]] (/ (- (Math/hypot (- px bx 0.5) (- py by 0.5)) 0.68) 1.38))
                                              bridges))
                          oasis (reduce min 1.0
                                        (map (fn [[ox oy]]
                                               (/ (- (Math/hypot (/ (- px ox 0.5) 6.1)
                                                                 (/ (- py oy 0.5) 5.0)) 0.96) 0.35))
                                             oases))
                          edge (if edge?
                                 (min 1.0
                                      (/ (+ (- px 54) (* 0.13 (Math/sin (* 2.7 py)))) 1.65)
                                      (/ (+ (- py 57) (* 0.16 (Math/sin (* 1.8 px)))) 1.8))
                                 1.0)
                          t (max 0.0 (min bridge oasis edge))
                          alpha (int (* 255 t t (- 3 (* 2 t))))]]
              (.setRGB image u v (unchecked-int
                                   (bit-or (bit-shift-left alpha 24) (bit-and 0xffffff (.getRGB sand u v))))))
            image))))))

(def ^:dynamic *ground-shadow-layers* nil)

(defn- shadow-bounds [camera]
  (-> camera (update :x - 256) (update :y - 128)
      (update :width + 512) (update :height + 256)))

(def ^:private feathered-bank
  (memoize
   (fn [[x y :as p] bounds bridge-bank?]
     (let [^BufferedImage source (if bridge-bank? (detailed-ground p) (study-bank p bounds))
           covered @water-study/world-restore-cells
           west? (not (covered [(dec x) y])) east? (not (covered [(inc x) y]))
           north? (not (covered [x (dec y)])) south? (not (covered [x (inc y)]))
           ^ints pixels (.getRGB source 0 0 64 64 nil 0 64)
           result (BufferedImage. 64 64 BufferedImage/TYPE_INT_ARGB_PRE)]
       (dotimes [v 64]
         (dotimes [u 64]
           (let [distance (min (if west? u 64) (if east? (- 63 u) 64)
                               (if north? v 64) (if south? (- 63 v) 64))
                 spread (+ 17.0 (* 5.0 (Math/sin (+ (* (+ (* x 64) u) 0.09)
                                                    (* (+ (* y 64) v) 0.14)))))
                 t (max 0.0 (min 1.0 (/ distance spread)))
                 i (+ u (* v 64))
                 original (bit-and 255 (unsigned-bit-shift-right (aget pixels i) 24))
                 alpha (int (* original t t (- 3 (* 2 t))))]
             (aset-int pixels i (unchecked-int (bit-or (bit-shift-left alpha 24)
                                                       (bit-and 0xFFFFFF (aget pixels i))))))))
       (.setRGB result 0 0 64 64 pixels 0 64)
       result))))

(defn- draw-view-ground! [graphics objects camera scenery]
  (draw-ground! graphics objects camera)
  (draw-regional-valley! graphics camera)
  (world-terrain/draw! graphics camera scenery)
  (when (:canyon-system? scenery)
    (doseq [[x y :as cell] (visible-cells camera 0)
            :when (and (canyon-system/region? cell) (not (landscape/wet-cells cell)))]
      (.drawImage ^Graphics2D graphics ^BufferedImage (canyon-sand cell)
                  (int (* x tile-size)) (int (* y tile-size)) nil))
    (draw-canyon-bridges! graphics camera))
  (when (and config/meadows? (:world-art scenery))
    (meadows/draw! graphics camera))
  (forest/draw-ground! graphics camera scenery)
  (when (and config/meadows? (:world-art scenery) (< (:y camera) 3072))
    (doseq [[x y :as p] (visible-cells camera 0)
            :when (and (or (meadows/road-finish? p)
                           (and config/final-polish? (< y 48)
                                (not (landscape/wet-cells p)) (not (landscape/bridge-cells p))
                                (#{:plains :deciduous :conifer} (landscape/biome p))))
                       (or (layout/road-cells p) (some layout/road-cells (layout/neighbors p))))
            :let [^BufferedImage image (if config/final-polish?
                                         (road-art/final-image p)
                                         (road-art/meadow-image p))]
            :when image]
      (.drawImage ^Graphics2D graphics image (* x tile-size) (* y tile-size) nil)))
  (when (seq layout/settlement-surfaces)
    (doseq [[x y :as p] (visible-cells camera 0)
            :let [material (layout/settlement-surfaces p)]
            :when (and material (not (objects p)))
            :let [sides [[x (dec y)] [(inc x) y] [x (inc y)] [(dec x) y]]
                  mask (reduce + (keep-indexed (fn [i side]
                                               (when (or (layout/settlement-surfaces side)
                                                         (layout/road-cells side))
                                                 (bit-shift-left 1 i)))
                                             sides))
                  stone-mask (reduce + (keep-indexed #(when (= material (layout/settlement-surfaces %2))
                                                        (bit-shift-left 1 %1))
                                                      sides))]]
      (.drawImage ^Graphics2D graphics ^BufferedImage (settlement-surface p material mask stone-mask)
                  (* x tile-size) (* y tile-size) nil)))
  (when (and (contains? (relief/draw! graphics camera scenery) :canyon) canyon/enabled?)
    (when-not (relief/draw-decks! graphics camera scenery)
      (draw-canyon-bridges! graphics camera)))
  (southern-art/draw! graphics camera scenery)
  (world-props/draw-stairs! graphics camera scenery)
  (when (water-study/options scenery)
    (let [study (water-study/scene scenery)
          bridge-banks (water-study/bridge-banks scenery)]
      (doseq [[x y :as p] (water-study/restore-cells scenery camera)
              :let [px (* x tile-size) py (* y tile-size)]
              :when (intersects? camera {:x px :y py :width tile-size :height tile-size})]
        (let [bridge-bank? (or (contains? bridge-banks p)
                               (and (= :river (water-study/options scenery)) (= y 36)))]
          (.drawImage graphics ^BufferedImage (cond
                                              (and config/final-polish? (water-study/global? scenery)
                                                   (< y 56) (not (landscape/wet-cells p)))
                                              (feathered-bank p (:bounds study) bridge-bank?)
                                              bridge-bank? (detailed-ground p)
                                              :else (study-bank p (when (water-study/natural? scenery) (:bounds study))))
                      px py nil))
        (when-let [road (road-image p)]
          (.drawImage graphics ^BufferedImage road px py nil)))
      (water-study/draw! graphics camera scenery)
      (when (and study (water-study/global? scenery))
        (doseq [{:keys [x y width height image rockbed] :as fall} @falls
                :when (intersects? camera fall)]
          (.drawImage graphics ^BufferedImage (or rockbed image)
                      (int x) (int y) (int width) (int height) nil)))))
  (when (:biome-polish? scenery)
    (biome-polish/draw-ground! graphics (visible-cells camera 0)))
  (world-terrain/draw-water-plants! graphics camera scenery)
  (when (and config/wetlands? (:world-art scenery))
    (wetlands/draw! graphics camera))
  (when (= :world (:forest-study scenery))
    (let [^Graphics2D g graphics
          view (shadow-bounds camera)]
      (doseq [{:keys [ground-shadow? forest-shadow]}
              (or *ground-shadow-layers* (scene-sprites objects view scenery))
              :when ground-shadow?]
        (.drawImage g ^BufferedImage (:image forest-shadow)
                    (int (:x forest-shadow)) (int (:y forest-shadow)) nil)))))

(def ^:private canopy-kinds #{:tree :tree-tall :tree-small :broadleaf-tree :autumn-tree :frost-pine})
(def ^:private wind-kinds (into canopy-kinds [:tall-grass :reeds :rushes :forest-fern]))
(def ^:private ambient-kinds (into wind-kinds [:lantern :campfire :ember-pit :built-house :house]))

(def ^:private damaged-sprite
  (memoize
   (fn [^BufferedImage image tier]
     (let [w (.getWidth image) h (.getHeight image)
           out (BufferedImage. w h BufferedImage/TYPE_INT_ARGB)
           g (.createGraphics out)
           marks (take (case tier :light 1 :heavy 3 :critical 6 0)
                       [[0.48 0.57] [0.30 0.65] [0.69 0.66] [0.57 0.38] [0.72 0.51] [0.42 0.74]])]
       (try
         (.drawImage g image 0 0 nil)
         (.setComposite g AlphaComposite/SrcAtop)
         (doseq [[u v] marks
                 :let [x (int (* w u)) y (int (* h v))]]
           (.setColor g (Color. 43 32 28 218))
           (.drawLine g x y (+ x 5) (+ y 7))
           (.drawLine g (+ x 5) (+ y 7) (+ x 1) (+ y 12))
           (.drawLine g (+ x 5) (+ y 7) (+ x 12) (+ y 9))
           (.setColor g (Color. 211 171 121 190))
           (.drawLine g (inc x) y (+ x 6) (+ y 6))
           (when (= tier :critical)
             (.setColor g (Color. 46 34 28 120))
             (.fillRect g (- x 7) (+ y 6) 10 5)))
         (finally (.dispose g)))
       out))))

(def ^:private impact-image
  (memoize
   (fn [^BufferedImage image]
     (let [w (.getWidth image) h (.getHeight image)
           out (BufferedImage. w h BufferedImage/TYPE_INT_ARGB)
           g (.createGraphics out)]
       (try
         (.drawImage g image 0 0 nil)
         (.setComposite g AlphaComposite/SrcAtop)
         (.setColor g (Color. 255 103 74))
         (.fillRect g 0 0 w h)
         (finally (.dispose g)))
       out))))

(defn draw-building-impacts! [^Graphics2D graphics layers events camera ox oy now]
  (let [anchors (into #{} (keep #(when (and (= :damage (:kind %)) (< (- now (:at %)) 155))
                                   (:anchor %))) events)]
    (when (seq anchors)
      (let [^Graphics2D g (.create graphics)
            [cx cy] (raster-origin camera)]
        (try
          (.clipRect g ox oy (:width camera) (:height camera))
          (.setComposite g (AlphaComposite/getInstance AlphaComposite/SRC_OVER (float 0.31)))
          (doseq [{:keys [position image x y] :as layer} layers
                  :when (and (anchors position) (intersects? camera layer))]
            (.drawImage g ^BufferedImage (impact-image image) (+ ox (- x cx)) (+ oy (- y cy)) nil))
          (finally (.dispose g)))))))

(defn- ambient! [^Graphics2D g {:keys [kind x y width height foot-y]} phase]
  (let [time (+ phase (mod (+ x y) 47))
        cx (+ x (quot width 2))
        particles? (:particles @theme/settings)]
    (case kind
      (:ember-pit :campfire)
      (let [fy (- foot-y 24)]
        (.setColor g (Color. 254 185 70 205))
        (.fillRect g (+ cx (- (mod time 5) 3)) (- fy (mod time 8)) 5 8)
        (.setColor g (Color. 255 235 146))
        (.fillRect g (- cx 1) (- fy 2) 3 6)
        (doseq [i [0 12 24] :when particles?]
          (let [rise (mod (+ time i) 34)]
            (.setColor g (Color. 117 112 106 (- 100 (* rise 2))))
            (.fillRect g (+ cx (quot rise 3)) (- fy rise 9) (+ 4 (quot rise 5)) 4))))
      (:built-house :house)
      (doseq [i [0 13 26] :when particles?]
        (let [rise (mod (+ time i) 38)]
          (.setColor g (Color. 159 157 145 (- 112 (* rise 2))))
          (.fillRect g (+ x (int (* width 0.65)) (quot rise 3))
                     (- (+ y (int (* height 0.28))) rise) (+ 5 (quot rise 6)) 4)))
      :lantern (when (< (mod time 11) 7)
                 (.setColor g (Color. 255 222 126 183))
                 (.fillRect g (+ cx 11) (- foot-y 28) 3 4))
      (when (and particles? (canopy-kinds kind) (< (mod time 53) 17))
        (let [fall (mod time 53)]
          (.setColor g (Color. 198 161 80 208))
          (.fillRect g (+ cx 22 (quot fall 2)) (+ y 35 (* 2 fall)) 3 2))))))

(def ^:private relief-actor-samples
  (vec (for [dx [-12 0 12] dy [-22 -11 0 11 19]] [dx dy])))

(def ^:private relief-occlusion-mask
  (delay
    (let [image (BufferedImage. 208 208 BufferedImage/TYPE_INT_ARGB_PRE)
          g (.createGraphics image)]
      (try
        (.setPaint g (java.awt.RadialGradientPaint.
                      (float 104) (float 104) (float 104)
                      (float-array [0 0.30 0.68 1])
                      (into-array Color [(Color. 0 0 0 255) (Color. 0 0 0 220)
                                         (Color. 0 0 0 85) (Color. 0 0 0 0)])))
        (.fillRect g 0 0 208 208)
        (finally (.dispose g)))
      image)))

(defn- draw-local-occlusion! [^Graphics2D graphics ^BufferedImage image
                              {:keys [x y width height foot-y]} characters]
  (let [radius 104
        actors (for [{cx :x cy :y depth :foot-y} characters
                     :let [cy (+ cy 14)
                           strength (min 0.78 (* 0.78 (/ (- foot-y depth) 24.0)))]
                     :when (and (pos? strength)
                                (< (- x radius) cx (+ x width radius))
                                (< (- y radius) cy (+ y height radius)))]
                 [cx cy strength])]
    (if-not (seq actors)
      (.drawImage graphics image (int x) (int y) nil)
      (let [left (max x (long (Math/floor (- (apply min (map first actors)) radius))))
            top (max y (long (Math/floor (- (apply min (map second actors)) radius))))
            right (min (+ x width) (long (Math/ceil (+ (apply max (map first actors)) radius))))
            bottom (min (+ y height) (long (Math/ceil (+ (apply max (map second actors)) radius))))
            patch (BufferedImage. (- right left) (- bottom top) BufferedImage/TYPE_INT_ARGB_PRE)
            ^Graphics2D g (.createGraphics patch)]
        (try
          (.drawImage g image (int (- x left)) (int (- y top)) nil)
          (.setComposite g AlphaComposite/DstOut)
          (doseq [[cx cy strength] actors]
            (if config/final-polish?
              (do
                (.setComposite g (AlphaComposite/getInstance AlphaComposite/DST_OUT (float strength)))
                (.drawImage g ^BufferedImage @relief-occlusion-mask
                            (int (Math/round (double (- cx left radius))))
                            (int (Math/round (double (- cy top radius)))) nil))
              (do
                (.setPaint g (java.awt.RadialGradientPaint.
                          (float (- cx left)) (float (- cy top)) (float radius)
                          (float-array [0 0.30 0.68 1])
                          (into-array Color [(Color. 0 0 0 (int (* 255 strength)))
                                             (Color. 0 0 0 (int (* 220 strength)))
                                             (Color. 0 0 0 (int (* 85 strength)))
                                             (Color. 0 0 0 0)])))
                (.fillRect g (int (- cx left radius)) (int (- cy top radius)) (* 2 radius) (* 2 radius)))))
          (finally (.dispose g)))
        (doseq [[l t r b] [[x y (+ x width) top]
                           [x bottom (+ x width) (+ y height)]
                           [x top left bottom]
                           [right top (+ x width) bottom]]
                :when (and (< l r) (< t b))]
          (.drawImage graphics image (int l) (int t) (int r) (int b)
                      (int (- l x)) (int (- t y)) (int (- r x)) (int (- b y)) nil))
        (.drawImage graphics patch (int left) (int top) nil)))))

(defn- canopy-opacity [^BufferedImage image x y width height foot-y characters]
  (reduce (fn [opacity {px :x py :y feet :foot-y}]
            (let [ix (- px x) iy (- py y)
                  extent (min (+ ix 14) (+ (- width ix) 14)
                              (+ iy 16) (+ (- height iy) 16)
                              (- foot-y feet))]
              (if (pos? extent)
                (let [overlap (count
                               (for [dx [-12 -6 0 6 12] dy [-14 -7 0 7 14]
                                     :let [sx (int (+ ix dx)) sy (int (+ iy dy))]
                                     :when (and (<= 0 sx (dec width)) (<= 0 sy (dec height))
                                                (not (zero? (unsigned-bit-shift-right (.getRGB image sx sy) 24))))]
                                 1))
                      strength (* (min 1.0 (/ extent 12.0)) (min 1.0 (/ overlap 10.0)))]
                  (min opacity (- 1.0 (* 0.67 strength))))
                opacity)))
          1.0 characters))

(defn- draw-layer! [^Graphics2D graphics {:keys [^BufferedImage image x y width height kind foot-y building? damage-tier natural? forest-tree? forest-v2-variant]
                                          :as layer} characters phase]
  (let [cut (int (* height 0.74))
        ^BufferedImage image (if (#{:light :heavy :critical} damage-tier) (damaged-sprite image damage-tier) image)
        wind (if (and (pos? phase) (wind-kinds kind))
               (int (Math/round (* 2.0 (Math/sin (+ (* phase 0.32) (* x 0.031)))))) 0)
        ridge? (or (and v5/enabled? (ridge-kinds kind))
                   (#{:mountain-face :mountain-camp :canyon-face :canyon-camp :relief-rock} kind))
        fade-height (if (or building? (= kind :house) ridge? forest-tree?) height cut)
        partial (when (and config/forest-integrated? (some? forest-v2-variant))
                  (canopy-opacity image x y width height foot-y characters))
        faded? (if partial
                 (< partial 1.0)
                 (and (not (:local-occlusion? layer))
                    (or (canopy-kinds kind) building? (= kind :house) ridge?)
                    (some (fn [{px :x py :y feet :foot-y}]
                            (when (<= feet foot-y)
                              (if natural?
                                (some (fn [[dx dy]]
                                        (let [sx (+ px dx) sy (+ py dy)]
                                          (and (< x sx (+ x width)) (< y sy (+ y fade-height))
                                               (pos? (unsigned-bit-shift-right
                                                (.getRGB image (int (- sx x)) (int (- sy y))) 24)))))
                                      relief-actor-samples)
                                (and (< x px (+ x width)) (< y py (+ y fade-height))
                                     (pos? (unsigned-bit-shift-right
                                            (.getRGB image (int (- px x)) (int (- py y))) 24))))))
                          characters)))]
    (cond
      (:local-occlusion? layer) (draw-local-occlusion! graphics image layer characters)
      faded?
      (let [original (.getComposite graphics)]
        (try
          (.setComposite graphics (AlphaComposite/getInstance AlphaComposite/SRC_OVER
                                                             (float (or partial (cond forest-tree? 0.33 ridge? 0.55 :else 0.40)))))
          (.drawImage graphics image (int (+ x wind)) (int y) (int (+ x width wind)) (int (+ y fade-height))
                      0 0 (int width) (int fade-height) nil)
          (finally (.setComposite graphics original)))
        (when (< fade-height height)
          (.drawImage graphics image (int x) (int (+ y fade-height)) (int (+ x width)) (int (+ y height))
                      0 (int fade-height) (int width) (int height) nil)))
      :else (cond
        (zero? wind)
        (.drawImage graphics image (int x) (int y) nil)
        (:ground-shadow? layer)
        (.drawImage graphics ^BufferedImage (forest/wind-frame image wind cut)
                    (int (- x 2)) (int y) nil)
        :else
        (do (.drawImage graphics image (int (+ x wind)) (int y) (int (+ x width wind)) (int (+ y cut))
                        0 0 (int width) cut nil)
            (.drawImage graphics image (int x) (int (+ y cut)) (int (+ x width)) (int (+ y height))
                        0 cut (int width) (int height) nil))))
    (when (and (pos? phase) (ambient-kinds kind))
      (ambient! graphics layer phase))))

(def ^:private contact-shadow
  (memoize
   (fn [width]
     (let [image (BufferedImage. width 13 BufferedImage/TYPE_INT_ARGB)
           ^Graphics2D g (.createGraphics image)]
       (try
         (.setColor g (Color. 25 28 23 44))
         (.fillOval g 0 0 width 13)
         (finally (.dispose g)))
       image))))

(defn- draw-regional-stairs! [^Graphics2D graphics camera stairs]
  (doseq [{:keys [steps]} stairs
          [x y :as cell] [(first steps) (peek steps)]
          :let [cx (+ (* x tile-size) 32)
                cy (- (* (inc y) tile-size) (layout/surface-lift cell))]
          :when (intersects? camera {:x (- cx 42) :y (- cy 26) :width 84 :height 52})]
    (.setColor graphics (Color. 104 97 79 160))
    (.fillPolygon graphics
                  (int-array [(- cx 32) (- cx 21) (+ cx 24) (+ cx 36) (+ cx 16) (- cx 23)])
                  (int-array [(- cy 8) (- cy 21) (- cy 14) (+ cy 8) (+ cy 21) (+ cy 16)]) 6)
    (doseq [[dx dy] [[-24 1] [-17 8] [15 11] [24 -4] [10 -13] [-10 -16]]]
      (.setColor graphics (Color. 134 126 108))
      (.fillRect graphics (+ cx dx) (+ cy dy) 5 3)))
  (doseq [{:keys [steps]} stairs
          [[x y :as from] [_ end-y :as to]] (partition 2 1 steps)
          :let [left (+ (* x tile-size) 11)
                start (- (* (inc y) tile-size) (layout/surface-lift from))
                end (- (* (inc end-y) tile-size) (layout/surface-lift to))
                north (min start end)
                span (abs (- start end))]
          :when (intersects? camera {:x left :y north :width 42 :height (+ span 5)})
          i (range 4)
          :let [top (+ north (quot (* i span) 4))
                h (max 3 (- (quot (* (inc i) span) 4) (quot (* i span) 4)))]]
    (.setColor graphics (Color. 52 51 49 176))
    (when config/terrain-polish?
      (.fillPolygon graphics
                    (int-array [(- left 9) (- left 4) (+ left 46) (+ left 50) (+ left 40) (- left 4)])
                    (int-array [(+ top h) top (- top 2) (+ top h) (+ top h 5) (+ top h 3)]) 6))
    (.fillPolygon graphics
                  (int-array [(- left 4) (- left 1) (+ left 42) (+ left 45) (+ left 39) left])
                  (int-array [(+ top h) top (- top 1) (+ top h 2) (+ top h 4) (+ top h 3)]) 6)
    (.setColor graphics (if (even? (+ y i)) (Color. 144 137 120) (Color. 127 123 109)))
    (.fillRect graphics (+ left (mod (+ y i) 3)) top (- 42 (mod (+ 2 y i) 4)) h)
    (.setColor graphics (Color. 170 161 140))
    (.fillRect graphics left top 42 2)
    (.setColor graphics (Color. 92 88 81))
    (.fillRect graphics (+ left 2) (+ top h -2) 38 2)
    (.fillRect graphics (+ left 9 (mod (+ (* 7 i) y) 25)) (+ top 2) 1 (max 1 (- h 3)))))

(defn- draw-layers! [^Graphics2D graphics players camera poses sprites phase]
  (.setFont graphics (Font. "Arial" Font/BOLD 14))
  (let [characters (vec (player-markers players))
        ground-actors (vec (remove :on-stairs? characters))]
    (doseq [{:keys [kind x width foot-y building? forest-shadow ground-shadow?]} sprites
            :when (and (not ground-shadow?) (or (canopy-kinds kind) building? (ridge-kinds kind)))]
      (if forest-shadow
        (.drawImage graphics ^BufferedImage (:image forest-shadow)
                    (int (:x forest-shadow)) (int (:y forest-shadow)) nil)
        (let [w (max 14 (quot width 2))]
          (.drawImage graphics ^BufferedImage (contact-shadow w)
                      (+ x (quot (- width w) 2)) (- foot-y 15) nil))))
    (loop [scenery (seq (remove :on-platform? sprites))
           actors (seq (sort-by (juxt :foot-y :x) ground-actors))]
      (let [sprite (first scenery)
            actor (first actors)]
        (cond
          (and actor (or (nil? sprite) (<= (:foot-y actor) (:foot-y sprite))))
          (do (draw-player! graphics camera poses actor)
              (recur scenery (next actors)))

          sprite
          (do (if (#{:meadow-decor :wetland-plant} (:kind sprite))
                (.drawImage graphics ^BufferedImage (:image sprite) (int (:x sprite)) (int (:y sprite)) nil)
                (draw-layer! graphics sprite ground-actors phase))
              (recur (next scenery) actors)))))
    (when (or layout/mountain-region layout/canyon-region)
      (draw-regional-stairs! graphics camera (:stairs layout/mountain-region))
      (draw-regional-stairs! graphics camera (:stairs layout/canyon-region))
      (when layout/canyon-region
        (doseq [{:keys [^BufferedImage image x y] :as deck} @canyon-deck-images
                :when (intersects? camera deck)]
          (.drawImage graphics image (int x) (int y) nil)))
      (doseq [sprite (filter :on-platform? sprites)]
        (draw-layer! graphics sprite [] phase))
      (doseq [actor (sort-by (juxt :foot-y :x) (filter :on-stairs? characters))]
        (.drawImage graphics ^BufferedImage (contact-shadow 32)
                    (int (- (:x actor) 16)) (int (- (:foot-y actor) 5)) nil)
        (draw-player! graphics camera poses actor)))))

(defn- covers? [{left :x top :y w :width h :height} {:keys [x y width height]}]
  (and (<= left x) (<= top y)
       (<= (+ x width) (+ left w))
       (<= (+ y height) (+ top h))))

(defn- intersection [a b]
  (let [x (max (:x a) (:x b))
        y (max (:y a) (:y b))
        right (min (+ (:x a) (:width a)) (+ (:x b) (:width b)))
        bottom (min (+ (:y a) (:height a)) (+ (:y b) (:height b)))]
    (when (and (< x right) (< y bottom))
      {:x x :y y :width (- right x) :height (- bottom y)})))

(defn- exposed-strips [{:keys [x y width height]} {left :x top :y w :width h :height}]
  (let [right (+ left w) bottom (+ top h)]
    (for [[sx sy sw sh] [[x y width (- top y)]
                         [x bottom width (- (+ y height) bottom)]
                         [x top (- left x) h]
                         [right top (- (+ x width) right) h]]
          :when (and (pos? sw) (pos? sh))]
      {:x sx :y sy :width sw :height sh})))

(defn- prepare-ground! [^Graphics2D graphics bounds objects previous scenery]
  (if-let [overlap (when previous (intersection bounds (:bounds previous)))]
    (do
      (draw-ground-image! graphics previous)
      (doseq [{:keys [x y width height] :as strip} (exposed-strips bounds overlap)]
        (let [g ^Graphics2D (.create graphics)]
          (try
            (.clipRect g x y width height)
            (draw-view-ground! g objects strip scenery)
            (finally (.dispose g))))))
    (draw-view-ground! graphics objects bounds scenery)))

(defn prepare-viewport [previous objects camera scenery]
  (let [scale (:raster-scale camera 1)
        previous (when (= scale (get-in previous [:bounds :raster-scale] 1)) previous)
        same-objects? (and previous (= objects (:objects previous)))
        same-ground? (and (= (relief/options scenery) (relief/options (:scenery previous)))
                          (= (forest/options scenery) (forest/options (:scenery previous)))
                          (= (water-study/options scenery) (water-study/options (:scenery previous)))
                          (= (water-study/revision scenery) (water-study/revision (:scenery previous)))
                          (= (:canyon-system? scenery) (:canyon-system? (:scenery previous)))
                          (= (:biome-polish? scenery) (:biome-polish? (:scenery previous)))
                          (= (:world-art scenery) (:world-art (:scenery previous)))
                          (= (:southern-art scenery) (:southern-art (:scenery previous))))]
    (if (and same-objects? (= scenery (:scenery previous)) (covers? (:bounds previous) camera))
      previous
      (let [{:keys [x y width height]} camera
            pad (* (if (and config/final-polish? (:world-art scenery) (>= width 1280))
                     (if (>= width 1920) 10 7)
                     (if (and config/forest-integrated? (:world-art scenery) (>= width 1920)
                            (or (< y 2304)
                                (and config/wetlands? (<= 2560 x 4480) (<= 2304 y 3584))))
                     9
                     (if (>= width 1920)
                     (if (:world-art scenery) 6 4)
                     (if (:world-art scenery) 3 2))))
                   tile-size)
            ;; Align cache origins so overlapping areas copy on the same raster grid.
            alignment (if (ratio? scale) (long (denominator scale)) 1)
            align (fn [coordinate]
                    (* alignment (quot (max 0 (- (long (Math/floor coordinate)) pad)) alignment)))
            left (align x)
            top (align y)
            right (min world-pixel-width (+ (long (Math/ceil (+ x width))) pad))
            bottom (min world-pixel-height (+ (long (Math/ceil (+ y height))) pad))
            bounds (cond-> {:x left :y top :width (- right left) :height (- bottom top)}
                     (not= 1 scale) (assoc :raster-scale scale))
            [raster-w raster-h] (raster-size bounds)
            image (BufferedImage. raster-w raster-h BufferedImage/TYPE_INT_RGB)
            graphics (.createGraphics image)]
        (try
          (raster-transform! graphics bounds)
          (binding [*ground-shadow-layers* (when (and config/final-polish? previous
                                                       (= :world (:forest-study scenery)))
                                              (filterv :ground-shadow?
                                                       (scene-sprites objects (shadow-bounds bounds) scenery)))]
            (prepare-ground! graphics bounds objects (when (and same-objects? same-ground?) previous) scenery))
          (finally (.dispose graphics)))
        {:bounds bounds :ground image :layers (vec (scene-sprites objects bounds scenery))
         :objects objects :scenery scenery
         :ripples (when-not (water-study/global-active? scenery) (ripples-in bounds))}))))

(defn render-viewport
  ([previous players camera poses prepared] (render-viewport previous players camera poses prepared 0))
  ([^BufferedImage previous players camera poses {:keys [layers ripples scenery] :as prepared} phase]
  (let [[width height] (raster-size camera)
        target (if (and previous (= width (.getWidth previous)) (= height (.getHeight previous)))
                 previous
                 (BufferedImage. width height BufferedImage/TYPE_INT_RGB))
        graphics (.createGraphics target)]
    (try
      (raster-transform! graphics camera)
      (draw-ground-image! graphics prepared)
      (draw-water-motion! graphics camera phase ripples scenery)
      (draw-layers! graphics players camera poses (filter #(intersects? camera %) layers) phase)
      (finally (.dispose graphics)))
    target)))

(defn render-scene
  ([players objects camera] (render-scene players objects camera {}))
  ([players objects camera poses] (render-scene players objects camera poses {}))
  ([players objects camera poses scenery]
   (let [result (BufferedImage. (:width camera) (:height camera) BufferedImage/TYPE_INT_ARGB)
         graphics (.createGraphics result)]
     (try
       (viewport-transform! graphics camera)
       (draw-view-ground! graphics objects camera scenery)
       (draw-water-motion! graphics camera 0
                           (when-not (water-study/global-active? scenery) (ripples-in camera))
                           scenery)
       (draw-layers! graphics players camera poses (scene-sprites objects camera scenery) 0)
       (finally (.dispose graphics)))
     result)))

(require '[clojure.java.io :as io]
         '[settlement.config :as config]
         '[settlement.forest :as forest]
         '[settlement.forest-ground :as ground]
         '[settlement.forest-overhaul :as forest-v1]
         '[settlement.layout :as layout])

(import '[java.awt.image BufferedImage DirectColorModel] '[javax.imageio ImageIO])

(def v2-pixel-model (DirectColorModel. 25 0xFF0000 0xFF00 0xFF 0x1000000))

(defn v2-bitmask [w h]
  (BufferedImage. v2-pixel-model (.createCompatibleWritableRaster v2-pixel-model w h) false nil))

(defn read-forest-sheet [name columns size total]
  (let [^BufferedImage image
        (ImageIO/read (io/resource (str "images/forest_visual_v2/" name ".png")))]
    (mapv (fn [i] (.getSubimage image (* (mod i columns) size) (* (quot i columns) size) size size))
          (range total))))

(def v2-trees (delay (read-forest-sheet "trees" 3 256 27)))
(def v2-props (delay (read-forest-sheet "understory" 6 32 36)))
(def v2-soil (delay (read-forest-sheet "soil" 6 96 18)))
(def v2-soil-pixels
  (delay (mapv (fn [^BufferedImage image] (.getRGB image 0 0 96 96 nil 0 96)) @v2-soil)))

(def v2-sprites
  (delay
    (mapv (fn [^BufferedImage image]
            (let [solid (for [y (range 256) x (range 256)
                              :when (not (zero? (unsigned-bit-shift-right (.getRGB image x y) 24)))]
                          [x y])
                  xs (map first solid) ys (map second solid)
                  x (apply min xs) y (apply min ys)
                  w (inc (- (apply max xs) x)) h (inc (- (apply max ys) y))
                  sprite (v2-bitmask w h)]
              (.setRGB sprite 0 0 w h (.getRGB image x y w h nil 0 w) 0 w)
              {:image sprite :width w :height h :dx (- x 128) :dy (- y 235)}))
          @v2-trees)))

(def v2-wind-frame
  (memoize
   (fn [^BufferedImage source wind cut]
     (let [w (.getWidth source) h (.getHeight source)
           target (v2-bitmask (+ w 4) h)]
       (.setRGB target (+ 2 wind) 0 w cut (.getRGB source 0 0 w cut nil 0 w) 0 w)
       (.setRGB target 2 cut w (- h cut) (.getRGB source 0 cut w (- h cut) nil 0 w) 0 w)
       target))))

(def demo-stand (atom nil))

(defn v2-tree [layer variant]
  (let [{:keys [x y width height foot-y]} layer
        {dx :dx dy :dy :as sprite} (@v2-sprites variant)]
    (merge layer (dissoc sprite :dx :dy)
           {:x (+ x (quot width 2) dx) :y (+ foot-y dy) :forest-v2-variant variant})))

(defn with-forest-v2 [run]
  (let [decorate forest/decorate
        variant forest-v1/tree-variant
        wind-frame forest/wind-frame
        age (fn [value position]
              (if (= 0 (mod value 3))
                (if (zero? (mod (hash [position :seedling]) 3)) 0 1)
                (mod value 3)))]
    (with-redefs [config/forest-overhaul? true
                  forest-v1/soil-pixels v2-soil-pixels
                  forest-v1/undergrowth v2-props
                  forest/wind-frame (fn [^BufferedImage image wind cut]
                                      (if (identical? (.getColorModel image) v2-pixel-model)
                                        (v2-wind-frame image wind cut)
                                        (wind-frame image wind cut)))
                  forest/decorate (fn [scenery layer]
                                    (let [{p :position id :forest-variant :as placed} (decorate scenery layer)]
                                      (cond
                                        (some? id)
                                        (let [species (or @demo-stand (quot id 3))]
                                          (v2-tree placed (+ (* 3 species) (age id p))))
                                        (:woodland-sapling? placed)
                                        (let [species (or @demo-stand (quot (variant p (ground/site p)) 3))]
                                          (v2-tree placed (* 3 species)))
                                        :else placed)))]
      (run))))

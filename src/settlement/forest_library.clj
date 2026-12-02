(ns settlement.forest-library
  (:require [clojure.java.io :as io])
  (:import [java.awt Color]
           [java.awt.image BufferedImage DirectColorModel] [javax.imageio ImageIO]))

(def v2-pixel-model (DirectColorModel. 25 0xFF0000 0xFF00 0xFF 0x1000000))

(defn v2-bitmask [w h]
  (BufferedImage. v2-pixel-model (.createCompatibleWritableRaster v2-pixel-model w h) false nil))

(defn read-forest-sheet [name columns size total]
  (let [^BufferedImage image
        (ImageIO/read (io/resource (str "images/" name ".png")))]
    (mapv (fn [i] (.getSubimage image (* (mod i columns) size) (* (quot i columns) size) size size))
          (range total))))

(def v2-trees (delay (read-forest-sheet "forest_v7_2_2/trees" 3 256 27)))
(def v2-props (delay (read-forest-sheet "forest_visual_v2/understory" 6 32 36)))
(def v2-soil (delay (read-forest-sheet "forest_visual_v2/soil" 6 96 18)))
(def v2-soil-pixels
  (delay (mapv (fn [^BufferedImage image] (.getRGB image 0 0 96 96 nil 0 96)) @v2-soil)))

(defn- opaque-bounds [^ints pixels]
  (loop [i 0 left 256 top 256 right -1 bottom -1]
    (if (= i (alength pixels))
      [left top (inc (- right left)) (inc (- bottom top))]
      (if (zero? (unsigned-bit-shift-right (aget pixels i) 24))
        (recur (inc i) left top right bottom)
        (let [x (bit-and i 255) y (unsigned-bit-shift-right i 8)]
          (recur (inc i) (min left x) (min top y) (max right x) (max bottom y)))))))

(def v2-sprites
  (delay
    (mapv (fn [^BufferedImage image]
            (let [[x y w h] (opaque-bounds (.getRGB image 0 0 256 256 nil 0 256))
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

(def ^:private shadow
  (memoize
   (fn [width]
     (let [image (BufferedImage. (+ width 30) 42 BufferedImage/TYPE_INT_ARGB_PRE)
           g (.createGraphics image)]
       (try
         (doseq [[x y w h alpha] [[8 5 width 31 11] [13 10 (- width 8) 23 13]
                                  [18 14 (- width 17) 16 16] [12 13 26 10 45]]]
           (.setColor g (Color. 24 33 23 alpha))
           (.fillOval g x y w h))
         (finally (.dispose g)))
       image))))

(defn at-root [layer variant cx foot]
  (let [{:keys [dx dy width] :as sprite} (@v2-sprites variant)]
    (merge layer (dissoc sprite :dx :dy)
           {:x (+ cx dx) :y (+ foot dy) :foot-y foot
            :forest-tree? true :natural? true :ground-shadow? true
            :forest-v2-variant variant
            :forest-shadow {:image (shadow (max 38 (quot (* width 3) 4)))
                            :x (- cx 23) :y (- foot 18)}})))

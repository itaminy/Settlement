(ns settlement.southern-art
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [settlement.config :as config]
            [settlement.relief :as relief])
  (:import [java.awt Graphics2D]
           [java.awt.image BufferedImage]
           [javax.imageio ImageIO]))

(def ^:private atlas
  (delay (when-let [resource (io/resource "southern_v7_1.edn")]
           (edn/read-string (slurp resource)))))

(def ^:private image
  (memoize (fn [asset]
             (ImageIO/read (io/resource (str "images/southern_v7_1/" asset))))))

(defn draw! [^Graphics2D graphics camera scenery]
  (when (:southern-art scenery)
    (when-not (= config/world-seed (:seed @atlas))
      (throw (ex-info "Bake the World V7.1 terrain atlas for the selected seed."
                      {:seed config/world-seed :atlas-seed (:seed @atlas)})))
    (doseq [{:keys [asset x y width height] :as tile} (:tiles @atlas)
            :when (relief/intersects? camera tile)]
      (.drawImage graphics ^BufferedImage (image asset) (int x) (int y)
                  (int width) (int height) nil))))

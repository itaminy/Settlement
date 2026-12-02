(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7.clj"))
(require '[settlement.mountain-system :as mountains])

(def polish-output (io/file "docs/previews/mountain_visual_polish_v2"))
(def scratch (io/file ".settlement/m711-polish-gallery"))

(defn assemble! [names destination columns width height]
  (let [result (BufferedImage. (* width columns) (* height (quot (+ (count names) (dec columns)) columns))
                                BufferedImage/TYPE_INT_RGB)
        g (.createGraphics result)]
    (try
      (.setColor g (java.awt.Color. 26 28 28))
      (.fillRect g 0 0 (.getWidth result) (.getHeight result))
      (.setColor g java.awt.Color/WHITE)
      (.setFont g (java.awt.Font. "SansSerif" java.awt.Font/PLAIN 18))
      (doseq [[i name] (map-indexed vector names)
              :let [x (* (mod i columns) width)
                    y (* (quot i columns) height)
                    shot (ImageIO/read (io/file scratch (str name ".png")))
                    scale (min (/ width (double (.getWidth shot))) (/ (- height 27) (double (.getHeight shot))))
                    w (int (* scale (.getWidth shot))) h (int (* scale (.getHeight shot)))]]
        (.drawImage g shot (+ x (quot (- width w) 2)) y w h nil)
        (.drawString g name (+ x 9) (+ y height -7)))
      (ImageIO/write result "png" (io/file polish-output destination))
      (finally (.dispose g)))))

(.mkdirs polish-output)
(if (some #{"--catalog"} *command-line-args*)
  (let [ids (sort (keys @mountains/additions))
        overlay (atom nil)
        original render/scene-sprites
        draw (fn [objects camera scenery]
               (let [{:keys [image width height] :as layer} (render/mountain-addition-layer [@overlay [24 46]])
                     scale (min 1.0 (/ 960.0 width) (/ 540.0 height))
                     w (int (* width scale)) h (int (* height scale))]
                 (sort-by (juxt :foot-y :x :kind)
                          (conj (vec (original objects camera scenery))
                                (assoc layer :x (- 1568 (quot w 2)) :y (- 2854 (quot h 2))
                                       :width w :height h :image (render/scale-image image w h))))))
        old-scene scene-state]
    (binding [*output* scratch]
      (with-redefs [render/scene-sprites draw
                    scene-state (fn [view] (reset! overlay (first view)) (old-scene view))]
        (capture-scenes! "Mountain Visual Polish V2" (mapv #(vector % [24 44] nil) ids) #{})))
    (assemble! ids "03-library.png" 2 580 362))
  (do
    (assert layout/mountain-region)
    (binding [*output* polish-output]
      (capture-scenes! "Settlement | Mountain Visual Polish V2"
                       [["04-peaks" [8 80] nil] ["05-foothills" [6 56] nil]
                        ["06-south-edge" [28 94] nil] ["08-lake-and-waterfall" [28 69] nil]] #{})
      (overview! "01-world" [0 0 6400 6400])
      (overview! "02-southwest" [0 3200 3200 6400]))
    (binding [*output* scratch]
      (capture-scenes! "Settlement | Mountain Visual Polish V2"
                       [["Stairway and terrace" [10 54] [10 55]]
                        ["Passable rock arch" [20 57] [20 57]]] #{}))
    (assemble! ["Stairway and terrace" "Passable rock arch"] "07-stair-terrace-arch.png" 2 648 432)))
(shutdown-agents)

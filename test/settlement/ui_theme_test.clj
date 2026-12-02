(ns settlement.ui-theme-test
  (:require [clojure.test :refer [deftest is]]
            [settlement.gui :as gui]
            [settlement.ui-menu :as menu]
            [settlement.ui-theme :as theme]
            [settlement.viewport :as viewport]
            [settlement.world :as world])
  (:import [java.awt Color Dimension]
           [java.awt.event MouseEvent]
           [java.awt.image BufferedImage]
           [java.io File]
           [javax.swing JButton JPanel SwingUtilities]))

(deftest fixed-viewport-paints-and-routes-at-the-same-scale
  (SwingUtilities/invokeAndWait
    (fn []
      (let [hits (atom 0)
            button (menu/on-click! (JButton. "Test") #(swap! hits inc))
            content (doto (JPanel. nil) (.setBackground Color/RED) (.add button))
            host (viewport/host content)
            mouse (.getComponent host 0)
            click! (fn [x y]
                     (doseq [id [MouseEvent/MOUSE_PRESSED MouseEvent/MOUSE_RELEASED MouseEvent/MOUSE_CLICKED]]
                       (.dispatchEvent mouse (MouseEvent. mouse id 0 0 x y 1 false MouseEvent/BUTTON1))))
            image (BufferedImage. 1000 800 BufferedImage/TYPE_INT_RGB)
            graphics (.createGraphics image)]
        (.setBounds button 910 490 100 100)
        (.setSize host 1000 800)
        (.doLayout host)
        (try (.paint host graphics) (finally (.dispose graphics)))
        (is (= (Dimension. 1920 1080) (.getSize content)))
        (is (= (.getRGB Color/BLACK) (.getRGB image 500 100)))
        (is (= (.getRGB Color/RED) (.getRGB image 100 400)))
        (is (= [960 540] (viewport/logical-point (viewport/fit 1000 800) 500 400)))
        (is (= [960 540] (viewport/logical-point (viewport/fit 2560 1080) 1280 540)))
        (click! 500 100)
        (is (zero? @hits))
        (click! 500 400)
        (is (= 1 @hits))
        (is (not (contains? ((:values (menu/settings-panel))) :resolution)))))))

(deftest display-settings-round-trip-including-disabled-switches
  (let [file (doto (File/createTempFile "settlement-ui-" ".edn") (.deleteOnExit))
        original @theme/settings
        chosen {:fullscreen true :scale 115 :fps 120
                :animations false :particles false :damage-numbers false
                :names false :minimap :large}]
    (try
      (binding [theme/*settings-file* (.getPath file)]
        (spit file (pr-str (assoc chosen :resolution "896×640")) :encoding "UTF-8")
        (reset! theme/settings theme/defaults)
        (is (= chosen (theme/load!)))
        (is (= chosen (theme/save! (assoc chosen :resolution "2560×1440"))))
        (is (= chosen (read-string (slurp file :encoding "UTF-8"))))
        (is (= 60 (:fps (theme/normalize {:fps 1}))))
        (is (= :normal (:minimap (theme/normalize {:minimap :unknown}))))
        (is (= "02:05" (gui/format-duration 125900))))
      (finally (reset! theme/settings original)))))

(deftest scaled-viewport-preserves-swing-child-painting
  (SwingUtilities/invokeAndWait
    (fn []
      (let [painting-for-print? (atom false)
            content (proxy [JPanel] []
                      (paintComponent [graphics]
                        (reset! painting-for-print? (.isPaintingForPrint this))
                        (proxy-super paintComponent graphics)
                        (.setColor graphics Color/RED)
                        (.fillRect graphics 0 0 960 1080)
                        (.setColor graphics Color/BLUE)
                        (.fillRect graphics 960 0 960 1080)))
            host (viewport/host content)]
        (doseq [[w h] [[1280 720] [1920 1080] [2560 1440]]]
          (let [image (BufferedImage. w h BufferedImage/TYPE_INT_RGB)
                graphics (.createGraphics image)]
            (.setSize host w h)
            (.doLayout host)
            (try (.printAll host graphics) (finally (.dispose graphics)))
            ;; Swing transfers paint flags through paintChildren, including the flag
            ;; that prevents descendants from re-entering the active repaint buffer.
            (is @painting-for-print? (str w "×" h))
            (is (= (.getRGB Color/RED) (.getRGB image (dec (quot w 2)) (quot h 2))))
            (is (= (.getRGB Color/BLUE) (.getRGB image (quot w 2) (quot h 2))))))))))

(deftest server-duration-stops-at-victory
  (let [clock (atom 0)
        world-state (ref {:match world/initial-match :players {} :objects {}})]
    (with-redefs [world/world world-state world/combat-time #(deref clock)]
      (world/initialize-bandits!)
      (reset! clock 14000)
      (is (= 14000 (:match-duration-ms (world/get-world))))
      (dosync
        (alter world/world (fn [state]
                             (#'world/recalculate-match
                               (assoc state :objects
                                      (zipmap (range 5) (repeat {:type :building :team :blue :kind :mine})))))))
      (reset! clock 21000)
      (is (= :finished (get-in (world/get-world) [:match :phase])))
      (is (= 14000 (:match-duration-ms (world/get-world)))))))

(ns settlement.viewport
  (:import [java.awt Color Dimension Graphics2D RenderingHints]
           [java.awt.event MouseAdapter MouseEvent MouseWheelEvent]
           [javax.swing JComponent JLayeredPane JPanel RepaintManager SwingUtilities]))

(def width 1920)
(def height 1080)
(def raster-width 1280)
(def raster-height 720)
(def raster-scale (/ raster-width width))

(defn fit [w h]
  (let [scale (min (/ w (double width)) (/ h (double height)))]
    {:scale scale :x (/ (- w (* width scale)) 2.0)
     :y (/ (- h (* height scale)) 2.0)}))

(defn logical-point [{:keys [scale x y]} px py]
  (when (pos? scale)
    [(int (Math/floor (/ (- px x) scale)))
     (int (Math/floor (/ (- py y) scale)))]))

(defn- transform [host]
  (fit (.getWidth host) (.getHeight host)))

(defn- enclosing-host [component]
  (loop [parent (.getParent component)]
    (when parent
      (if (and (instance? JComponent parent) (.getClientProperty parent ::canvas))
        parent
        (recur (.getParent parent))))))

(def ^:private repaint-routing
  (delay
    (RepaintManager/setCurrentManager
      (proxy [RepaintManager] []
        (addDirtyRegion [component x y w h]
          (if-let [host (and (instance? JComponent component) (enclosing-host component))]
            ;; Swing would clip the logical dirty rectangle to the physical parent bounds.
            (when (.isShowing component)
              (proxy-super addDirtyRegion host 0 0 (.getWidth host) (.getHeight host)))
            (proxy-super addDirtyRegion component x y w h)))))))

(defn popup-position [component x y]
  (if-let [host (enclosing-host component)]
    (let [point (SwingUtilities/convertPoint component x y host)
          {:keys [scale] ox :x oy :y} (transform host)]
      [host (int (+ ox (* scale (.x point))))
       (int (+ oy (* scale (.y point))))])
    [component x y]))

(defn- route-mouse! [host canvas overlay]
  (let [hover (volatile! nil)
        pressed (volatile! nil)
        clicked (volatile! nil)
        forward! (fn [target id ^MouseEvent event x y]
                   (when target
                     (let [p (SwingUtilities/convertPoint canvas x y target)
                           args-x (.x p)
                           args-y (.y p)
                           modifiers (.getModifiersEx event)]
                       (.dispatchEvent target
                         (if (instance? MouseWheelEvent event)
                           (let [^MouseWheelEvent wheel event]
                             (MouseWheelEvent. target id (.getWhen event) modifiers args-x args-y
                                               (.getXOnScreen event) (.getYOnScreen event)
                                               (.getClickCount event) (.isPopupTrigger event)
                                               (.getScrollType wheel) (.getScrollAmount wheel)
                                               (.getWheelRotation wheel) (.getPreciseWheelRotation wheel)))
                           (MouseEvent. target id (.getWhen event) modifiers args-x args-y
                                        (.getXOnScreen event) (.getYOnScreen event) (.getClickCount event)
                                        (.isPopupTrigger event)
                                        (if (#{MouseEvent/MOUSE_ENTERED MouseEvent/MOUSE_EXITED} id)
                                          MouseEvent/NOBUTTON (.getButton event))))))))
        route! (fn [^MouseEvent event]
                 (when-let [[x y] (logical-point (transform host) (.getX event) (.getY event))]
                   (let [id (.getID event)
                         hit (when (and (not= id MouseEvent/MOUSE_EXITED)
                                        (<= 0 x (dec width)) (<= 0 y (dec height)))
                               (SwingUtilities/getDeepestComponentAt canvas x y))]
                     (when-not (identical? hit @hover)
                       (forward! @hover MouseEvent/MOUSE_EXITED event x y)
                       (vreset! hover hit)
                       (forward! hit MouseEvent/MOUSE_ENTERED event x y)
                       (.setCursor overlay (when hit (.getCursor hit))))
                     (condp = id
                       MouseEvent/MOUSE_ENTERED nil
                       MouseEvent/MOUSE_EXITED nil
                       MouseEvent/MOUSE_PRESSED
                       (do (vreset! pressed hit) (vreset! clicked nil) (forward! hit id event x y))
                       MouseEvent/MOUSE_RELEASED
                       (do (forward! @pressed id event x y)
                           (vreset! clicked (when (identical? hit @pressed) hit))
                           (vreset! pressed nil))
                       MouseEvent/MOUSE_CLICKED (forward! @clicked id event x y)
                       MouseEvent/MOUSE_DRAGGED (forward! @pressed id event x y)
                       (forward! hit id event x y)))))
        listener (proxy [MouseAdapter] []
                   (mouseEntered [e] (route! e))
                   (mouseExited [e] (route! e))
                   (mousePressed [e] (route! e))
                   (mouseReleased [e] (route! e))
                   (mouseClicked [e] (route! e))
                   (mouseMoved [e] (route! e))
                   (mouseDragged [e] (route! e))
                   (mouseWheelMoved [e] (route! e)))]
    (.addMouseListener overlay listener)
    (.addMouseMotionListener overlay listener)
    (.addMouseWheelListener overlay listener)))

(defn host [content & [glass]]
  ;; Keep Swing layout and game input in logical pixels; only the host knows the window size.
  (let [canvas (JLayeredPane.)
        overlay (doto (JPanel.) (.setOpaque false) (.setFocusable false))
        pane (proxy [JPanel] [nil]
               (addNotify []
                 @repaint-routing
                 (proxy-super addNotify))
               (doLayout []
                 (.setBounds overlay 0 0 (.getWidth this) (.getHeight this))
                 (.setBounds canvas 0 0 width height)
                 (.setBounds content 0 0 width height)
                 (when glass (.setBounds glass 0 0 width height)))
               (isPaintingOrigin [] true)
               (isOptimizedDrawingEnabled [] false)
               (paintImmediately [_ _ _ _]
                 (proxy-super paintImmediately 0 0 (.getWidth this) (.getHeight this)))
               (paintChildren [g]
                 (let [{:keys [scale x y]} (transform this)
                       ^Graphics2D copy (.create ^Graphics2D g)]
                   (try
                     (when (pos? scale)
                       (.translate copy (double x) (double y))
                       (.scale copy scale scale)
                       (.clipRect copy 0 0 width height)
                       (.setRenderingHint copy RenderingHints/KEY_INTERPOLATION
                                          RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
                       ;; Swing must propagate the current buffering and printing
                       ;; state to the logical canvas and its descendants.
                       (proxy-super paintChildren copy))
                     (finally (.dispose copy))))))]
    (.setBackground pane Color/BLACK)
    (.setPreferredSize pane (Dimension. width height))
    (.putClientProperty pane ::canvas canvas)
    (.add canvas content JLayeredPane/DEFAULT_LAYER)
    (when glass (.add canvas glass JLayeredPane/PALETTE_LAYER))
    (.add pane overlay)
    (.add pane canvas)
    (route-mouse! pane canvas overlay)
    pane))
